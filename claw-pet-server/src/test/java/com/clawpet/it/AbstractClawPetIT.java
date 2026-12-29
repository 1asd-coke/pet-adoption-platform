package com.clawpet.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * 集成测试基类：真实 Spring 上下文 + MySQL + Redis + 完整安全过滤链。
 * 子类负责提供数据库/Redis 连接（Testcontainers 或本地测试库）。
 */
@SpringBootTest(properties = {
        "jwt.secret=IntegrationTestSecretKey12345678901234567890",
        "upload.path=target/test-upload-it",
        "app.cors.allowed-origins=http://localhost:3001"
})
@AutoConfigureMockMvc
@AutoConfigureObservability
@Sql(scripts = {"/db/schema-test.sql", "/db/reset-test.sql"},
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
public abstract class AbstractClawPetIT {

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected ObjectMapper objectMapper;
    @Autowired
    protected StringRedisTemplate redisTemplate;

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    protected String login(String username, String password) throws Exception {
        String key = "it-" + UUID.randomUUID();
        redisTemplate.opsForValue().set("captcha:" + key, "7");
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password,
                                "captchaKey", key,
                                "captchaCode", "7"))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode body = json(result);
        assertThat(body.get("code").asInt()).isEqualTo(200);
        return body.get("data").get("token").asText();
    }

    protected MockHttpServletRequestBuilder authGet(String token, String url) {
        return get(url).header("Authorization", "Bearer " + token);
    }

    protected MockHttpServletRequestBuilder authPost(String token, String url, Object body) throws Exception {
        return post(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    protected MockHttpServletRequestBuilder authPut(String token, String url, Object body) throws Exception {
        return put(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    protected void assertBusinessError(MvcResult result, int expectedCode) throws Exception {
        JsonNode body = json(result);
        assertThat(body.get("code").asInt())
                .as("response=%s", result.getResponse().getContentAsString())
                .isEqualTo(expectedCode);
    }

    @Test
    void 完整领养链路_申请_冲突_审核_记录_回访_故事展示() throws Exception {
        String userToken = login("user", "admin123");
        String user2Token = login("user2", "admin123");
        String adminToken = login("admin", "admin123");

        MvcResult petList = mockMvc.perform(get("/api/pet/list?page=1&size=20")).andReturn();
        assertThat(petList.getResponse().getStatus()).isEqualTo(200);
        JsonNode listBody = json(petList);
        assertThat(listBody.get("data").get("records").size()).isGreaterThanOrEqualTo(4);
        for (JsonNode pet : listBody.get("data").get("records")) {
            assertThat(pet.get("id").asLong()).isNotEqualTo(5L);
        }

        MvcResult apply = mockMvc.perform(authPost(userToken, "/api/adopt/apply", Map.of("petId", 1)))
                .andReturn();
        assertThat(apply.getResponse().getStatus()).isEqualTo(200);
        assertBusinessError(apply, 200);

        MvcResult conflict = mockMvc.perform(authPost(user2Token, "/api/adopt/apply", Map.of("petId", 1)))
                .andReturn();
        assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
        assertBusinessError(conflict, 409);

        MvcResult offline = mockMvc.perform(authPost(userToken, "/api/adopt/apply", Map.of("petId", 4)))
                .andReturn();
        assertThat(offline.getResponse().getStatus()).isEqualTo(409);

        MvcResult myList = mockMvc.perform(authGet(userToken, "/api/adopt/list?page=1&size=10")).andReturn();
        JsonNode myApps = json(myList).get("data").get("records");
        assertThat(myApps.size()).isEqualTo(1);
        long appId = myApps.get(0).get("id").asLong();
        assertThat(json(myList).get("data").get("records").get(0).get("status").asText()).isEqualTo("pending");

        MvcResult otherDetail = mockMvc.perform(authGet(user2Token, "/api/adopt/" + appId)).andReturn();
        assertThat(otherDetail.getResponse().getStatus()).isEqualTo(403);

        MvcResult review = mockMvc.perform(authPut(adminToken, "/api/adopt/review",
                Map.of("id", appId, "status", "approved"))).andReturn();
        assertThat(review.getResponse().getStatus()).isEqualTo(200);
        assertBusinessError(review, 200);

        MvcResult reviewAgain = mockMvc.perform(authPut(adminToken, "/api/adopt/review",
                Map.of("id", appId, "status", "approved"))).andReturn();
        assertThat(reviewAgain.getResponse().getStatus()).isEqualTo(409);

        // 审核通过后需签署电子协议才生成领养记录并完成宠物交接
        MvcResult recordBeforeSign = mockMvc.perform(authGet(adminToken, "/api/record/list?page=1&size=10")).andReturn();
        assertThat(json(recordBeforeSign).get("data").get("records").size()).isZero();

        MvcResult sign = mockMvc.perform(authPost(userToken, "/api/agreement/application/" + appId + "/sign",
                Map.of("signedName", "集成测试用户"))).andReturn();
        assertBusinessError(sign, 200);
        assertThat(json(sign).get("data").get("pdfUrl").asText())
                .startsWith("/profile/agreement/").endsWith(".pdf");
        MvcResult signAgain = mockMvc.perform(authPost(userToken, "/api/agreement/application/" + appId + "/sign",
                Map.of("signedName", "重复签署"))).andReturn();
        assertThat(signAgain.getResponse().getStatus()).isEqualTo(409);

        MvcResult plans = mockMvc.perform(authGet(userToken, "/api/followup-plans/my")).andReturn();
        assertThat(json(plans).get("data").size()).isEqualTo(3);

        MvcResult recordList = mockMvc.perform(authGet(adminToken, "/api/record/list?page=1&size=10")).andReturn();
        JsonNode records = json(recordList).get("data").get("records");
        assertThat(records.size()).isEqualTo(1);
        long recordId = records.get(0).get("id").asLong();

        MvcResult followup = mockMvc.perform(authPost(adminToken, "/api/record/followup",
                Map.of("recordId", recordId, "content", "恢复良好"))).andReturn();
        assertBusinessError(followup, 200);
        MvcResult followupAgain = mockMvc.perform(authPost(adminToken, "/api/record/followup",
                Map.of("recordId", recordId, "content", "重复回访"))).andReturn();
        assertThat(followupAgain.getResponse().getStatus()).isEqualTo(409);

        MvcResult petDetail = mockMvc.perform(get("/api/pet/1")).andReturn();
        assertThat(json(petDetail).get("data").get("status").asText()).isEqualTo("adopted");

        MvcResult publish = mockMvc.perform(authPost(userToken, "/api/adoption-story/" + recordId,
                Map.of("story", "它在新家很幸福"))).andReturn();
        assertBusinessError(publish, 200);
        MvcResult adminStories = mockMvc.perform(authGet(adminToken, "/api/adoption-story/admin-list")).andReturn();
        JsonNode storyList = json(adminStories).get("data");
        assertThat(storyList.size()).isEqualTo(1);
        long storyId = storyList.get(0).get("id").asLong();

        MvcResult showcase = mockMvc.perform(authPut(adminToken,
                "/api/adoption-story/" + storyId + "/showcase?showcase=true", Map.of())).andReturn();
        assertBusinessError(showcase, 200);
        MvcResult publicStories = mockMvc.perform(get("/api/adoption-story/list")).andReturn();
        JsonNode showcased = json(publicStories).get("data");
        assertThat(showcased.size()).isEqualTo(1);
        assertThat(showcased.get(0).get("petName").asText()).isEqualTo("集成测试奶糖");
        assertThat(showcased.get(0).get("adopterName").asText()).isEqualTo("用户");
    }

    @Test
    void 认证与令牌隔离_注册_改密_密保重置_WS票据() throws Exception {
        String username = "it_" + UUID.randomUUID().toString().substring(0, 8);
        String key = "it-" + UUID.randomUUID();
        redisTemplate.opsForValue().set("captcha:" + key, "7");
        MvcResult register = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "InitPass123",
                                "captchaKey", key,
                                "captchaCode", "7"))))
                .andReturn();
        assertBusinessError(register, 200);

        String token = login(username, "InitPass123");
        MvcResult me = mockMvc.perform(authGet(token, "/api/auth/me")).andReturn();
        JsonNode meData = json(me).get("data");
        assertThat(meData.get("username").asText()).isEqualTo(username);
        assertThat(meData.get("password").isNull()).isTrue();

        MvcResult wsTicket = mockMvc.perform(authPost(token, "/api/auth/ws-ticket", Map.of())).andReturn();
        assertBusinessError(wsTicket, 200);
        String ticket = json(wsTicket).get("data").get("ticket").asText();
        assertThat(redisTemplate.opsForValue().get("ws:ticket:" + ticket)).isNotBlank();

        MvcResult change = mockMvc.perform(authPost(token, "/api/auth/change-password",
                Map.of("oldPassword", "InitPass123", "newPassword", "Changed123"))).andReturn();
        assertBusinessError(change, 200);
        MvcResult oldLogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username, "password", "InitPass123",
                                "captchaKey", key, "captchaCode", "7"))))
                .andReturn();
        assertThat(oldLogin.getResponse().getStatus()).isEqualTo(400);
        String newToken = login(username, "Changed123");

        MvcResult addSq = mockMvc.perform(authPost(newToken, "/api/auth/security-question",
                Map.of("question", "我的小学", "answer", "实验一小"))).andReturn();
        assertBusinessError(addSq, 200);
        MvcResult questions = mockMvc.perform(get("/api/auth/forgot-password?username=" + username)).andReturn();
        JsonNode qs = json(questions).get("data");
        assertThat(qs.size()).isEqualTo(1);
        long questionId = Long.parseLong(qs.get(0).asText().split(":")[0]);

        MvcResult verifyAnswer = mockMvc.perform(post("/api/auth/verify-answer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username, "questionId", questionId, "answer", "实验一小"))))
                .andReturn();
        assertBusinessError(verifyAnswer, 200);
        String resetToken = json(verifyAnswer).get("data").asText();

        MvcResult resetOnBusiness = mockMvc.perform(authGet(resetToken, "/api/adopt/list")).andReturn();
        assertThat(resetOnBusiness.getResponse().getStatus()).isIn(401, 403);

        MvcResult reset = mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", resetToken, "newPassword", "ResetPass123"))))
                .andReturn();
        assertBusinessError(reset, 200);
        MvcResult reuse = mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", resetToken, "newPassword", "ResetPass456"))))
                .andReturn();
        assertThat(reuse.getResponse().getStatus()).isEqualTo(400);
        login(username, "ResetPass123");
    }

    @Test
    void 评论收藏通知_权限隔离与级联清理() throws Exception {
        String userToken = login("user", "admin123");
        String user2Token = login("user2", "admin123");

        MvcResult add = mockMvc.perform(authPost(userToken, "/api/comment",
                Map.of("petId", 3, "content", "这只狗狗好可爱"))).andReturn();
        assertBusinessError(add, 200);
        long commentId = json(add).get("data").asLong();

        MvcResult reply = mockMvc.perform(authPost(user2Token, "/api/comment",
                Map.of("petId", 3, "content", "同感", "parentId", commentId, "replyToUserId", 2))).andReturn();
        assertBusinessError(reply, 200);

        MvcResult publicList = mockMvc.perform(get("/api/comment/list/3?page=1&size=10")).andReturn();
        JsonNode comments = json(publicList).get("data").get("records");
        assertThat(comments.size()).isEqualTo(1);
        assertThat(comments.get(0).get("replies").size()).isEqualTo(1);

        MvcResult notifications = mockMvc.perform(authGet(userToken, "/api/notification/list?page=1&size=10"))
                .andReturn();
        JsonNode notifRecords = json(notifications).get("data").get("records");
        assertThat(notifRecords.size()).isGreaterThanOrEqualTo(1);
        assertThat(notifRecords.get(0).get("type").asText()).isEqualTo("COMMENT_REPLY");

        MvcResult forbiddenUpdate = mockMvc.perform(authPut(user2Token, "/api/comment/" + commentId,
                Map.of("content", "越权修改"))).andReturn();
        assertThat(forbiddenUpdate.getResponse().getStatus()).isEqualTo(403);
        MvcResult ownUpdate = mockMvc.perform(authPut(userToken, "/api/comment/" + commentId,
                Map.of("content", "修改后的评论"))).andReturn();
        assertBusinessError(ownUpdate, 200);

        MvcResult delete = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/comment/" + commentId).header("Authorization", "Bearer " + userToken)).andReturn();
        assertBusinessError(delete, 200);
        MvcResult afterDelete = mockMvc.perform(get("/api/comment/list/3")).andReturn();
        assertThat(json(afterDelete).get("data").get("records").size()).isZero();

        MvcResult fav = mockMvc.perform(authPost(userToken, "/api/favorite/2", Map.of())).andReturn();
        assertBusinessError(fav, 200);
        MvcResult favAgain = mockMvc.perform(authPost(userToken, "/api/favorite/2", Map.of())).andReturn();
        assertThat(favAgain.getResponse().getStatus()).isEqualTo(409);
        MvcResult favCheck = mockMvc.perform(authGet(userToken, "/api/favorite/check/2")).andReturn();
        assertThat(json(favCheck).get("data").asBoolean()).isTrue();
        MvcResult favList = mockMvc.perform(authGet(userToken, "/api/favorite/list")).andReturn();
        assertThat(json(favList).get("data").get(0).get("petName").asText()).isEqualTo("集成测试年糕");
        MvcResult favRemove = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/favorite/2").header("Authorization", "Bearer " + userToken)).andReturn();
        assertBusinessError(favRemove, 200);
        MvcResult favCheckAfter = mockMvc.perform(authGet(userToken, "/api/favorite/check/2")).andReturn();
        assertThat(json(favCheckAfter).get("data").asBoolean()).isFalse();
    }

    @Test
    void 上传校验_CORS_分页上限_管理员权限() throws Exception {
        String userToken = login("user", "admin123");
        String adminToken = login("admin", "admin123");

        MockMultipartFile badFile = new MockMultipartFile("file", "evil.txt", "text/plain", "hello".getBytes());
        MvcResult badUpload = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .multipart("/api/upload/pet-image").file(badFile)
                .header("Authorization", "Bearer " + userToken)).andReturn();
        assertBusinessError(badUpload, 400);

        MockMultipartFile fakeJpeg = new MockMultipartFile("file", "fake.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0});
        MvcResult fakeUpload = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .multipart("/api/upload/pet-image").file(fakeJpeg)
                .header("Authorization", "Bearer " + userToken)).andReturn();
        assertBusinessError(fakeUpload, 400);

        ByteArrayOutputStream jpegOut = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpg", jpegOut);
        byte[] jpeg = jpegOut.toByteArray();
        MockMultipartFile goodFile = new MockMultipartFile("file", "cat.jpg", "image/jpeg", jpeg);
        MvcResult goodUpload = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .multipart("/api/upload/pet-image").file(goodFile)
                .header("Authorization", "Bearer " + userToken)).andReturn();
        assertBusinessError(goodUpload, 200);
        assertThat(json(goodUpload).get("data").asText()).startsWith("/profile/pet/");

        MvcResult evilCors = mockMvc.perform(get("/api/pet/list").header("Origin", "http://evil.example"))
                .andReturn();
        String evilHeader = evilCors.getResponse().getHeader("Access-Control-Allow-Origin");
        assertThat(evilHeader == null || !evilHeader.equals("http://evil.example")).isTrue();
        MvcResult goodCors = mockMvc.perform(get("/api/pet/list").header("Origin", "http://localhost:3001"))
                .andReturn();
        assertThat(goodCors.getResponse().getHeader("Access-Control-Allow-Origin"))
                .isEqualTo("http://localhost:3001");

        MvcResult paging = mockMvc.perform(get("/api/pet/list?page=0&size=100000")).andReturn();
        assertThat(json(paging).get("data").get("size").asInt()).isEqualTo(100);
        assertThat(json(paging).get("data").get("current").asInt()).isEqualTo(1);

        MvcResult forbidden = mockMvc.perform(authGet(userToken, "/api/stats/dashboard")).andReturn();
        assertThat(forbidden.getResponse().getStatus()).isEqualTo(403);
        MvcResult allowed = mockMvc.perform(authGet(adminToken, "/api/stats/dashboard")).andReturn();
        assertBusinessError(allowed, 200);
        MvcResult cleanupStats = mockMvc.perform(authGet(adminToken, "/api/admin/cleanup/stats")).andReturn();
        assertBusinessError(cleanupStats, 200);
    }

    @Test
    void 信任闭环_协议回访审计黑名单导出与手机号流程() throws Exception {
        String userToken = login("user", "admin123");
        String user2Token = login("user2", "admin123");
        String adminToken = login("admin", "admin123");

        // 实名认证：用户提交资料进入 pending，管理员审核通过
        MvcResult profile = mockMvc.perform(authPut(userToken, "/api/profile", Map.of(
                "realName", "张三", "idCard", "110101199003078917", "phone", "13800000011"))).andReturn();
        assertBusinessError(profile, 200);
        MvcResult mePending = mockMvc.perform(authGet(userToken, "/api/auth/me")).andReturn();
        assertThat(json(mePending).get("data").get("authStatus").asText()).isEqualTo("pending");
        MvcResult requests = mockMvc.perform(authGet(adminToken, "/api/admin/real-name/requests")).andReturn();
        JsonNode requestRecords = json(requests).get("data").get("records");
        assertThat(requestRecords.size()).isGreaterThanOrEqualTo(1);
        assertThat(requestRecords.get(0).get("idCard").asText()).contains("*");
        MvcResult detail = mockMvc.perform(authGet(adminToken, "/api/admin/real-name/2")).andReturn();
        assertThat(json(detail).get("data").get("idCard").asText()).isEqualTo("110101199003078917");
        MvcResult reviewRealName = mockMvc.perform(authPut(adminToken, "/api/admin/real-name/2/review",
                Map.of("status", "verified"))).andReturn();
        assertBusinessError(reviewRealName, 200);
        MvcResult meVerified = mockMvc.perform(authGet(userToken, "/api/auth/me")).andReturn();
        assertThat(json(meVerified).get("data").get("authStatus").asText()).isEqualTo("verified");

        // 黑名单：加入后禁止申请，移出后可恢复申请
        MvcResult blacklistAdd = mockMvc.perform(authPost(adminToken, "/api/admin/blacklist",
                Map.of("userId", 3, "reason", "试点测试违约"))).andReturn();
        assertBusinessError(blacklistAdd, 200);
        long blacklistId = json(blacklistAdd).get("data").get("id").asLong();
        MvcResult blockedApply = mockMvc.perform(authPost(user2Token, "/api/adopt/apply", Map.of("petId", 2))).andReturn();
        assertThat(blockedApply.getResponse().getStatus()).isEqualTo(403);
        MvcResult blacklistRemove = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/admin/blacklist/" + blacklistId)
                .header("Authorization", "Bearer " + adminToken)).andReturn();
        assertBusinessError(blacklistRemove, 200);

        // 申请 → 审核通过 → 签署协议 → 生成 3 条回访计划
        MvcResult apply = mockMvc.perform(authPost(userToken, "/api/adopt/apply", Map.of("petId", 2))).andReturn();
        assertBusinessError(apply, 200);
        MvcResult myApps = mockMvc.perform(authGet(userToken, "/api/adopt/list?page=1&size=10")).andReturn();
        long appId = json(myApps).get("data").get("records").get(0).get("id").asLong();
        MvcResult review = mockMvc.perform(authPut(adminToken, "/api/adopt/review",
                Map.of("id", appId, "status", "approved"))).andReturn();
        assertBusinessError(review, 200);
        MvcResult template = mockMvc.perform(get("/api/agreement/template")).andReturn();
        assertBusinessError(template, 200);
        assertThat(json(template).get("data").get("version").asText()).isEqualTo("v1");
        MvcResult infoBefore = mockMvc.perform(authGet(userToken, "/api/agreement/application/" + appId)).andReturn();
        assertThat(json(infoBefore).get("data").get("signed").asBoolean()).isFalse();
        MvcResult sign = mockMvc.perform(authPost(userToken, "/api/agreement/application/" + appId + "/sign",
                Map.of("signedName", "张三"))).andReturn();
        assertBusinessError(sign, 200);
        assertThat(json(sign).get("data").get("contentHash").asText()).hasSize(64);
        MvcResult infoAfter = mockMvc.perform(authGet(userToken, "/api/agreement/application/" + appId)).andReturn();
        assertThat(json(infoAfter).get("data").get("signed").asBoolean()).isTrue();
        MvcResult plans = mockMvc.perform(authGet(userToken, "/api/followup-plans/my")).andReturn();
        assertThat(json(plans).get("data").size()).isEqualTo(3);
        long planId = json(plans).get("data").get(0).get("id").asLong();
        MvcResult completePlan = mockMvc.perform(authPost(adminToken,
                "/api/admin/followup-plans/" + planId + "/complete", Map.of("content", "7 天回访状态良好"))).andReturn();
        assertBusinessError(completePlan, 200);
        MvcResult runReminders = mockMvc.perform(authPost(adminToken,
                "/api/admin/followup-plans/run-reminders", Map.of())).andReturn();
        assertBusinessError(runReminders, 200);

        // 运营看板、审计日志、导出与 Outbox
        MvcResult overview = mockMvc.perform(authGet(adminToken, "/api/admin/trust/overview")).andReturn();
        JsonNode ov = json(overview).get("data");
        assertThat(ov.get("applicationApproved").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(ov.get("agreementSigned").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(ov.get("followupDone").asLong()).isGreaterThanOrEqualTo(1);
        MvcResult auditLogs = mockMvc.perform(authGet(adminToken,
                "/api/admin/audit-logs?page=1&size=50&action=SIGN_AGREEMENT")).andReturn();
        assertThat(json(auditLogs).get("data").get("records").size()).isGreaterThanOrEqualTo(1);
        MvcResult loginLogs = mockMvc.perform(authGet(adminToken, "/api/admin/login-logs?page=1&size=10")).andReturn();
        assertThat(json(loginLogs).get("data").get("records").size()).isGreaterThanOrEqualTo(1);
        MvcResult outbox = mockMvc.perform(authGet(adminToken, "/api/admin/outbox?page=1&size=10")).andReturn();
        assertBusinessError(outbox, 200);
        MvcResult export = mockMvc.perform(authGet(adminToken, "/api/admin/export/pets")).andReturn();
        assertThat(export.getResponse().getStatus()).isEqualTo(200);
        assertThat(export.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("奶糖").contains("名称");

        // 手机号验证码：绑定 → 登录 → 注册
        MvcResult smsBind = mockMvc.perform(post("/api/auth/sms-code").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("phone", "13800000021", "scene", "bind")))).andReturn();
        assertBusinessError(smsBind, 200);
        String bindCode = json(smsBind).get("data").get("devCode").asText();
        MvcResult bind = mockMvc.perform(authPost(user2Token, "/api/auth/phone-bind",
                Map.of("phone", "13800000021", "code", bindCode))).andReturn();
        assertBusinessError(bind, 200);
        MvcResult smsLogin = mockMvc.perform(post("/api/auth/sms-code").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("phone", "13800000021", "scene", "login")))).andReturn();
        String loginCode = json(smsLogin).get("data").get("devCode").asText();
        MvcResult phoneLogin = mockMvc.perform(post("/api/auth/phone-login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("phone", "13800000021", "code", loginCode)))).andReturn();
        assertBusinessError(phoneLogin, 200);
        assertThat(json(phoneLogin).get("data").get("token").asText()).isNotBlank();
        MvcResult smsRegister = mockMvc.perform(post("/api/auth/sms-code").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("phone", "13800000022", "scene", "register")))).andReturn();
        String registerCode = json(smsRegister).get("data").get("devCode").asText();
        MvcResult phoneRegister = mockMvc.perform(post("/api/auth/phone-register").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("phone", "13800000022", "code", registerCode,
                        "nickname", "手机用户")))).andReturn();
        assertBusinessError(phoneRegister, 200);
        assertThat(json(phoneRegister).get("data").get("user").get("username").asText()).isEqualTo("13800000022");
    }

    @Test
    void 工程化端点_健康检查_OpenAPI_指标与requestId() throws Exception {
        String userToken = login("user", "admin123");
        String adminToken = login("admin", "admin123");

        MvcResult health = mockMvc.perform(get("/actuator/health")).andReturn();
        assertThat(health.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(health).get("status").asText()).isEqualTo("UP");
        assertThat(health.getResponse().getHeader("X-Request-Id")).isNotBlank();

        MvcResult openapi = mockMvc.perform(get("/v3/api-docs")).andReturn();
        assertThat(openapi.getResponse().getStatus()).isEqualTo(200);
        JsonNode doc = json(openapi);
        assertThat(doc.get("openapi").asText()).startsWith("3.");
        int operationCount = 0;
        for (java.util.Iterator<String> it = doc.get("paths").fieldNames(); it.hasNext(); ) {
            operationCount += doc.get("paths").get(it.next()).size();
        }
        assertThat(operationCount).isGreaterThanOrEqualTo(81);
        MvcResult swagger = mockMvc.perform(get("/swagger-ui/index.html")).andReturn();
        assertThat(swagger.getResponse().getStatus()).isEqualTo(200);

        MvcResult prometheus = mockMvc.perform(get("/actuator/prometheus")
                .accept(MediaType.ALL)).andReturn();
        assertThat(prometheus.getResponse().getStatus())
                .as("body=%s", prometheus.getResponse().getContentAsString())
                .isEqualTo(200);
        assertThat(prometheus.getResponse().getContentAsString()).contains("jvm_memory");

        MvcResult metricsAsUser = mockMvc.perform(authGet(userToken, "/actuator/metrics")).andReturn();
        assertThat(metricsAsUser.getResponse().getStatus()).isEqualTo(403);
        MvcResult metricsAsAdmin = mockMvc.perform(authGet(adminToken, "/actuator/metrics")).andReturn();
        assertThat(metricsAsAdmin.getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void 探访预约与CSV导入_端到端() throws Exception {
        String userToken = login("user", "admin123");
        String adminToken = login("admin", "admin123");
        String tomorrow = java.time.LocalDate.now().plusDays(2).toString();

        // 预约探访 → 时段余量 → 我的预约 → 管理员审核通过 → 登记到访
        MvcResult create = mockMvc.perform(authPost(userToken, "/api/visit-appointments", Map.of(
                "petId", 1, "visitDate", tomorrow, "timeSlot", "09:00-11:00",
                "visitorName", "张三", "phone", "13800000000", "note", "想看看奶糖"))).andReturn();
        assertBusinessError(create, 200);
        long visitId = json(create).get("data").get("id").asLong();

        MvcResult slots = mockMvc.perform(authGet(userToken, "/api/visit-appointments/slots?date=" + tomorrow)).andReturn();
        assertBusinessError(slots, 200);
        assertThat(json(slots).get("data").get(0).get("booked").asInt()).isEqualTo(1);

        MvcResult my = mockMvc.perform(authGet(userToken, "/api/visit-appointments/my")).andReturn();
        assertThat(json(my).get("data").size()).isEqualTo(1);
        assertThat(json(my).get("data").get(0).get("petName").asText()).isEqualTo("集成测试奶糖");

        MvcResult adminList = mockMvc.perform(authGet(adminToken, "/api/admin/visit-appointments?page=1&size=10")).andReturn();
        assertThat(json(adminList).get("data").get("total").asInt()).isEqualTo(1);

        MvcResult approve = mockMvc.perform(authPut(adminToken, "/api/admin/visit-appointments/" + visitId + "/review",
                Map.of("status", "approved"))).andReturn();
        assertBusinessError(approve, 200);
        assertThat(json(approve).get("data").get("status").asText()).isEqualTo("approved");

        MvcResult complete = mockMvc.perform(authPut(adminToken, "/api/admin/visit-appointments/" + visitId + "/review",
                Map.of("status", "completed", "remark", "已到访"))).andReturn();
        assertBusinessError(complete, 200);
        assertThat(json(complete).get("data").get("status").asText()).isEqualTo("completed");

        MvcResult cancelCompleted = mockMvc.perform(put("/api/visit-appointments/" + visitId + "/cancel")
                .header("Authorization", "Bearer " + userToken)).andReturn();
        assertThat(cancelCompleted.getResponse().getStatus()).isEqualTo(400);

        // 模板下载 + 宠物 CSV 导入 + 历史领养记录 CSV 导入
        MvcResult template = mockMvc.perform(authGet(adminToken, "/api/admin/import/templates/pets")).andReturn();
        assertThat(template.getResponse().getStatus()).isEqualTo(200);
        assertThat(template.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("name,category,breed");

        String petCsv = "name,category,breed,age,gender,weight,healthStatus,vaccineStatus,description,image\n"
                + "导入测试犬,狗狗,柴犬,1岁,male,9kg,healthy,vaccinated,CSV 导入,\n"
                + "坏行,不存在分类,柴犬,1岁,male,9kg,healthy,vaccinated,,\n";
        MockMultipartFile petFile = new MockMultipartFile("file", "pets.csv", "text/csv",
                petCsv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        MvcResult importPets = mockMvc.perform(multipart("/api/admin/import/pets").file(petFile)
                .header("Authorization", "Bearer " + adminToken)).andReturn();
        assertBusinessError(importPets, 200);
        assertThat(json(importPets).get("data").get("success").asInt()).isEqualTo(1);
        assertThat(json(importPets).get("data").get("failed").asInt()).isEqualTo(1);

        MvcResult petSearch = mockMvc.perform(get("/api/pet/list?page=1&size=10&keyword=导入测试犬")).andReturn();
        JsonNode records = json(petSearch).get("data").get("records");
        assertThat(records.size()).isEqualTo(1);
        long newPetId = records.get(0).get("id").asLong();

        String recordCsv = "username,petName,adoptTime,followupStatus\n"
                + "user2,导入测试犬,2026-01-01 10:00:00,pending\n";
        MockMultipartFile recordFile = new MockMultipartFile("file", "records.csv", "text/csv",
                recordCsv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        MvcResult importRecords = mockMvc.perform(multipart("/api/admin/import/records").file(recordFile)
                .header("Authorization", "Bearer " + adminToken)).andReturn();
        assertBusinessError(importRecords, 200);
        assertThat(json(importRecords).get("data").get("success").asInt()).isEqualTo(1);

        MvcResult adoptedPet = mockMvc.perform(get("/api/pet/" + newPetId)).andReturn();
        assertThat(json(adoptedPet).get("data").get("status").asText()).isEqualTo("adopted");
    }
}
