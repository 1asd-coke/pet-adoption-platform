package com.clawpet.controller;

import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AgreementTemplate;
import com.clawpet.entity.Blacklist;
import com.clawpet.dto.LoginResponse;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.AdoptionAgreementMapper;
import com.clawpet.mapper.AgreementTemplateMapper;
import com.clawpet.mapper.AuditLogMapper;
import com.clawpet.mapper.BlacklistMapper;
import com.clawpet.mapper.FollowupPlanMapper;
import com.clawpet.mapper.LoginLogMapper;
import com.clawpet.mapper.NotificationOutboxMapper;
import com.clawpet.mapper.AdoptEventMapper;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.AdoptionGuideMapper;
import com.clawpet.mapper.AdoptionStoryMapper;
import com.clawpet.mapper.FollowupRecordMapper;
import com.clawpet.mapper.NotificationMapper;
import com.clawpet.mapper.PetCategoryMapper;
import com.clawpet.mapper.PetCommentMapper;
import com.clawpet.mapper.PetFavoriteMapper;
import com.clawpet.mapper.PetImageMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.PetTipMapper;
import com.clawpet.mapper.ShelterInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.mapper.UserSecurityQuestionMapper;
import com.clawpet.mapper.VisitAppointmentMapper;
import com.clawpet.security.JwtUtil;
import com.clawpet.service.AdoptService;
import com.clawpet.service.AdoptionGuideService;
import com.clawpet.service.AgreementService;
import com.clawpet.service.AuditService;
import com.clawpet.service.BlacklistService;
import com.clawpet.service.ExportService;
import com.clawpet.service.FollowupPlanService;
import com.clawpet.service.OutboxService;
import com.clawpet.service.SmsService;
import com.clawpet.service.TrustAdminService;
import com.clawpet.service.VisitAppointmentService;
import com.clawpet.service.ImportService;
import com.clawpet.service.AdoptionStoryService;
import com.clawpet.service.AuthService;
import com.clawpet.service.CategoryService;
import com.clawpet.service.CommentService;
import com.clawpet.service.FavoriteService;
import com.clawpet.service.NotificationService;
import com.clawpet.service.PetService;
import com.clawpet.service.PetTipService;
import com.clawpet.service.RecordService;
import com.clawpet.service.ShelterService;
import com.clawpet.service.StatsService;
import com.clawpet.task.FileCleanupTask;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * 115 个 REST 端点的接口/权限矩阵：
 * 公开接口游客可访问；需登录接口游客被拒、普通用户/管理员可访问；
 * 管理员接口游客被拒、普通用户 403、管理员 200。
 */
@WebMvcTest
@Import({com.clawpet.config.SecurityConfig.class,
        com.clawpet.security.JwtAuthenticationFilter.class, JwtUtil.class})
@TestPropertySource(properties = {
        "jwt.secret=TestSecretKeyForMockMvcUnitTest12345678901234567890",
        "upload.path=target/test-upload"
})
class ApiPermissionMatrixTest {

    enum Access { PUBLIC, AUTH, ADMIN }

    record Endpoint(String name, HttpMethod method, String path, Access access,
                    String body, boolean multipartFile) {
        @Override
        public String toString() {
            return method + " " + path + " [" + access + "]";
        }
    }

    private static final byte[] JPEG = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0};
    private static final String LOGIN_BODY = "{\"username\":\"user\",\"password\":\"oldpass123\","
            + "\"captchaKey\":\"k\",\"captchaCode\":\"1\"}";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private ObjectMapper objectMapper;

    @MockBean private AdoptService adoptService;
    @MockBean private AdoptionGuideService adoptionGuideService;
    @MockBean private AgreementService agreementService;
    @MockBean private AuditService auditService;
    @MockBean private BlacklistService blacklistService;
    @MockBean private ExportService exportService;
    @MockBean private FollowupPlanService followupPlanService;
    @MockBean private OutboxService outboxService;
    @MockBean private SmsService smsService;
    @MockBean private TrustAdminService trustAdminService;
    @MockBean private VisitAppointmentService visitAppointmentService;
    @MockBean private ImportService importService;
    @MockBean private AdoptionStoryService adoptionStoryService;
    @MockBean private AuthService authService;
    @MockBean private CategoryService categoryService;
    @MockBean private CommentService commentService;
    @MockBean private FavoriteService favoriteService;
    @MockBean private NotificationService notificationService;
    @MockBean private PetService petService;
    @MockBean private PetTipService petTipService;
    @MockBean private RecordService recordService;
    @MockBean private ShelterService shelterService;
    @MockBean private StatsService statsService;
    @MockBean private FileCleanupTask fileCleanupTask;
    @MockBean private AdoptApplicationMapper adoptApplicationMapper;
    @MockBean private AdoptionAgreementMapper adoptionAgreementMapper;
    @MockBean private AgreementTemplateMapper agreementTemplateMapper;
    @MockBean private AuditLogMapper auditLogMapper;
    @MockBean private BlacklistMapper blacklistMapper;
    @MockBean private FollowupPlanMapper followupPlanMapper;
    @MockBean private LoginLogMapper loginLogMapper;
    @MockBean private NotificationOutboxMapper notificationOutboxMapper;
    @MockBean private AdoptEventMapper adoptEventMapper;
    @MockBean private AdoptRecordMapper adoptRecordMapper;
    @MockBean private AdoptionGuideMapper adoptionGuideMapper;
    @MockBean private AdoptionStoryMapper adoptionStoryMapper;
    @MockBean private FollowupRecordMapper followupRecordMapper;
    @MockBean private NotificationMapper notificationMapper;
    @MockBean private PetCategoryMapper petCategoryMapper;
    @MockBean private PetCommentMapper petCommentMapper;
    @MockBean private PetFavoriteMapper petFavoriteMapper;
    @MockBean private PetImageMapper petImageMapper;
    @MockBean private PetInfoMapper petInfoMapper;
    @MockBean private PetTipMapper petTipMapper;
    @MockBean private ShelterInfoMapper shelterInfoMapper;
    @MockBean private UserMapper userMapper;
    @MockBean private UserSecurityQuestionMapper userSecurityQuestionMapper;
    @MockBean private VisitAppointmentMapper visitAppointmentMapper;
    @MockBean private DataSource dataSource;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisTemplate<String, Object> redisTemplate;

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                com.clawpet.entity.User.class);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(valueOps.getAndDelete(anyString())).thenReturn("1");
        lenient().when(valueOps.get(anyString())).thenReturn(null);
        lenient().when(valueOps.increment(anyString())).thenReturn(1L);
        lenient().when(redisTemplate.keys(anyString())).thenReturn(Collections.emptySet());
        lenient().when(authService.verifyPassword(anyLong(), anyString())).thenReturn(true);
        LoginResponse loginResp = new LoginResponse();
        LoginResponse.UserInfo userInfo = new LoginResponse.UserInfo();
        userInfo.setId(2L);
        userInfo.setUsername("user");
        loginResp.setToken("token");
        loginResp.setUser(userInfo);
        lenient().when(authService.login(any())).thenReturn(loginResp);
        lenient().when(authService.phoneLogin(anyString())).thenReturn(loginResp);
        lenient().when(authService.phoneRegister(anyString(), any())).thenReturn(loginResp);
        lenient().when(exportService.exportCsv(anyString())).thenReturn("id\n".getBytes());
        lenient().when(agreementService.getActiveTemplate()).thenReturn(new AgreementTemplate());
        Blacklist blacklist = new Blacklist();
        blacklist.setId(1L);
        blacklist.setReason("测试");
        lenient().when(blacklistService.add(anyLong(), anyString(), any(), anyLong(), any())).thenReturn(blacklist);
        Page<AdoptApplication> emptyApps = new Page<>(1, 10, 0);
        emptyApps.setRecords(Collections.emptyList());
        lenient().when(adoptService.listAll(anyInt(), anyInt(), any())).thenReturn(emptyApps);
        lenient().when(adoptService.listByUser(anyInt(), anyInt(), anyLong())).thenReturn(emptyApps);

        AdoptApplication app = new AdoptApplication();
        app.setId(1L);
        app.setPetId(1L);
        app.setUserId(1L);
        app.setStatus("pending");
        lenient().when(adoptService.getById(anyLong())).thenReturn(app);
        lenient().when(adoptRecordMapper.selectList(any())).thenReturn(List.of());
        lenient().when(adoptApplicationMapper.selectList(any())).thenReturn(List.of());

        lenient().when(fileCleanupTask.cleanupNow(anyBoolean()))
                .thenReturn(new FileCleanupTask.CleanupResult(0, 0, 1, List.of(), false));
        lenient().when(fileCleanupTask.getStats())
                .thenReturn(new FileCleanupTask.CleanupStats(0, 0, 0, 0, 0, 0, 0));

        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        lenient().when(dataSource.getConnection()).thenReturn(connection);
        lenient().when(connection.createStatement()).thenReturn(statement);
        lenient().when(statement.execute(anyString())).thenReturn(false);
        lenient().when(statement.getUpdateCount()).thenReturn(0);
    }

    static Stream<Endpoint> endpoints() {
        List<Endpoint> list = new ArrayList<>();
        // 公开接口（18）
        list.add(new Endpoint("验证码", HttpMethod.GET, "/api/auth/captcha", Access.PUBLIC, null, false));
        list.add(new Endpoint("登录", HttpMethod.POST, "/api/auth/login", Access.PUBLIC, LOGIN_BODY, false));
        list.add(new Endpoint("注册", HttpMethod.POST, "/api/auth/register", Access.PUBLIC, LOGIN_BODY, false));
        list.add(new Endpoint("当前用户", HttpMethod.GET, "/api/auth/me", Access.PUBLIC, null, false));
        list.add(new Endpoint("退出", HttpMethod.POST, "/api/auth/logout", Access.PUBLIC, null, false));
        list.add(new Endpoint("密保问题列表", HttpMethod.GET, "/api/auth/forgot-password?username=user", Access.PUBLIC, null, false));
        list.add(new Endpoint("验证密保", HttpMethod.POST, "/api/auth/verify-answer", Access.PUBLIC,
                "{\"username\":\"user\",\"questionId\":1,\"answer\":\"a\"}", false));
        list.add(new Endpoint("重置密码", HttpMethod.POST, "/api/auth/reset-password", Access.PUBLIC,
                "{\"token\":\"x\",\"newPassword\":\"newpass123\"}", false));
        list.add(new Endpoint("宠物列表", HttpMethod.GET, "/api/pet/list", Access.PUBLIC, null, false));
        list.add(new Endpoint("宠物详情", HttpMethod.GET, "/api/pet/1", Access.PUBLIC, null, false));
        list.add(new Endpoint("分类列表", HttpMethod.GET, "/api/category/list", Access.PUBLIC, null, false));
        list.add(new Endpoint("首页统计", HttpMethod.GET, "/api/stats/home", Access.PUBLIC, null, false));
        list.add(new Endpoint("评论列表", HttpMethod.GET, "/api/comment/list/1", Access.PUBLIC, null, false));
        list.add(new Endpoint("收容所", HttpMethod.GET, "/api/shelter", Access.PUBLIC, null, false));
        list.add(new Endpoint("故事展示", HttpMethod.GET, "/api/adoption-story/list", Access.PUBLIC, null, false));
        list.add(new Endpoint("领养须知", HttpMethod.GET, "/api/guide", Access.PUBLIC, null, false));
        list.add(new Endpoint("小常识列表", HttpMethod.GET, "/api/tip/list", Access.PUBLIC, null, false));
        list.add(new Endpoint("小常识详情", HttpMethod.GET, "/api/tip/1", Access.PUBLIC, null, false));
        list.add(new Endpoint("发送短信验证码", HttpMethod.POST, "/api/auth/sms-code", Access.PUBLIC,
                "{\"phone\":\"13800000000\",\"scene\":\"login\"}", false));
        list.add(new Endpoint("手机验证码登录", HttpMethod.POST, "/api/auth/phone-login", Access.PUBLIC,
                "{\"phone\":\"13800000000\",\"code\":\"123456\"}", false));
        list.add(new Endpoint("手机验证码注册", HttpMethod.POST, "/api/auth/phone-register", Access.PUBLIC,
                "{\"phone\":\"13800000000\",\"code\":\"123456\"}", false));
        list.add(new Endpoint("领养协议模板", HttpMethod.GET, "/api/agreement/template", Access.PUBLIC, null, false));

        // 需登录接口（34）
        list.add(new Endpoint("WS 票据", HttpMethod.POST, "/api/auth/ws-ticket", Access.AUTH, null, false));
        list.add(new Endpoint("修改密码", HttpMethod.POST, "/api/auth/change-password", Access.AUTH,
                "{\"oldPassword\":\"oldpass123\",\"newPassword\":\"newpass123\"}", false));
        list.add(new Endpoint("验证密码", HttpMethod.POST, "/api/auth/verify-password", Access.AUTH,
                "{\"password\":\"oldpass123\"}", false));
        list.add(new Endpoint("添加密保", HttpMethod.POST, "/api/auth/security-question", Access.AUTH,
                "{\"question\":\"q\",\"answer\":\"a\"}", false));
        list.add(new Endpoint("删除密保", HttpMethod.DELETE, "/api/auth/security-question/1", Access.AUTH, null, false));
        list.add(new Endpoint("上传宠物图", HttpMethod.POST, "/api/upload/pet-image", Access.AUTH, null, true));
        list.add(new Endpoint("上传头像", HttpMethod.POST, "/api/upload/avatar", Access.AUTH, null, true));
        list.add(new Endpoint("提交申请", HttpMethod.POST, "/api/adopt/apply", Access.AUTH, "{\"petId\":1}", false));
        list.add(new Endpoint("我的领养宠物", HttpMethod.GET, "/api/adopt/my-pets", Access.AUTH, null, false));
        list.add(new Endpoint("申请列表", HttpMethod.GET, "/api/adopt/list", Access.AUTH, null, false));
        list.add(new Endpoint("申请详情", HttpMethod.GET, "/api/adopt/1", Access.AUTH, null, false));
        list.add(new Endpoint("取消申请", HttpMethod.PUT, "/api/adopt/cancel/1", Access.AUTH, null, false));
        list.add(new Endpoint("发表评论", HttpMethod.POST, "/api/comment", Access.AUTH, "{\"petId\":1,\"content\":\"hi\"}", false));
        list.add(new Endpoint("修改评论", HttpMethod.PUT, "/api/comment/1", Access.AUTH, "{\"content\":\"hi\"}", false));
        list.add(new Endpoint("删除评论", HttpMethod.DELETE, "/api/comment/1", Access.AUTH, null, false));
        list.add(new Endpoint("我的评论", HttpMethod.GET, "/api/comment/my", Access.AUTH, null, false));
        list.add(new Endpoint("回复我的评论", HttpMethod.GET, "/api/comment/replied", Access.AUTH, null, false));
        list.add(new Endpoint("收藏列表", HttpMethod.GET, "/api/favorite/list", Access.AUTH, null, false));
        list.add(new Endpoint("收藏宠物", HttpMethod.POST, "/api/favorite/1", Access.AUTH, null, false));
        list.add(new Endpoint("取消收藏", HttpMethod.DELETE, "/api/favorite/1", Access.AUTH, null, false));
        list.add(new Endpoint("收藏检查", HttpMethod.GET, "/api/favorite/check/1", Access.AUTH, null, false));
        list.add(new Endpoint("通知列表", HttpMethod.GET, "/api/notification/list", Access.AUTH, null, false));
        list.add(new Endpoint("未读数", HttpMethod.GET, "/api/notification/unread-count", Access.AUTH, null, false));
        list.add(new Endpoint("标记已读", HttpMethod.PUT, "/api/notification/read/1", Access.AUTH, null, false));
        list.add(new Endpoint("全部已读", HttpMethod.PUT, "/api/notification/read-all", Access.AUTH, null, false));
        list.add(new Endpoint("删除通知", HttpMethod.DELETE, "/api/notification/1", Access.AUTH, null, false));
        list.add(new Endpoint("更新资料", HttpMethod.PUT, "/api/profile", Access.AUTH, "{\"nickname\":\"n\"}", false));
        list.add(new Endpoint("注销账号", HttpMethod.POST, "/api/profile/delete", Access.AUTH, null, false));
        list.add(new Endpoint("宠物分类列表", HttpMethod.GET, "/api/pet/category/list", Access.AUTH, null, false));
        list.add(new Endpoint("分类详情", HttpMethod.GET, "/api/category/1", Access.AUTH, null, false));
        list.add(new Endpoint("我的故事", HttpMethod.GET, "/api/adoption-story/my", Access.AUTH, null, false));
        list.add(new Endpoint("发布故事", HttpMethod.POST, "/api/adoption-story/1", Access.AUTH, "{\"story\":\"s\"}", false));
        list.add(new Endpoint("按故事ID编辑", HttpMethod.PUT, "/api/adoption-story/story/1", Access.AUTH, "{\"story\":\"s\"}", false));
        list.add(new Endpoint("按记录编辑故事", HttpMethod.PUT, "/api/adoption-story/1", Access.AUTH, "{\"story\":\"s\"}", false));
        list.add(new Endpoint("绑定手机号", HttpMethod.POST, "/api/auth/phone-bind", Access.AUTH,
                "{\"phone\":\"13800000000\",\"code\":\"123456\"}", false));
        list.add(new Endpoint("申请协议详情", HttpMethod.GET, "/api/agreement/application/1", Access.AUTH, null, false));
        list.add(new Endpoint("签署领养协议", HttpMethod.POST, "/api/agreement/application/1/sign", Access.AUTH,
                "{\"signedName\":\"张三\"}", false));
        list.add(new Endpoint("我的回访计划", HttpMethod.GET, "/api/followup-plans/my", Access.AUTH, null, false));
        list.add(new Endpoint("提交探访预约", HttpMethod.POST, "/api/visit-appointments", Access.AUTH,
                "{\"petId\":1,\"visitDate\":\"2027-01-15\",\"timeSlot\":\"09:00-11:00\",\"visitorName\":\"张三\",\"phone\":\"13800000000\"}", false));
        list.add(new Endpoint("我的探访预约", HttpMethod.GET, "/api/visit-appointments/my", Access.AUTH, null, false));
        list.add(new Endpoint("取消探访预约", HttpMethod.PUT, "/api/visit-appointments/1/cancel", Access.AUTH, null, false));
        list.add(new Endpoint("探访时段余量", HttpMethod.GET, "/api/visit-appointments/slots?date=2027-01-15", Access.AUTH, null, false));

        // 管理员接口（29）
        list.add(new Endpoint("新增宠物", HttpMethod.POST, "/api/pet", Access.ADMIN, "{\"name\":\"x\"}", false));
        list.add(new Endpoint("修改宠物", HttpMethod.PUT, "/api/pet", Access.ADMIN, "{\"id\":1,\"name\":\"x\"}", false));
        list.add(new Endpoint("删除宠物", HttpMethod.DELETE, "/api/pet/1", Access.ADMIN, null, false));
        list.add(new Endpoint("新增分类", HttpMethod.POST, "/api/category", Access.ADMIN, "{\"name\":\"x\"}", false));
        list.add(new Endpoint("修改分类", HttpMethod.PUT, "/api/category/1", Access.ADMIN, "{\"name\":\"x\"}", false));
        list.add(new Endpoint("删除分类", HttpMethod.DELETE, "/api/category/1", Access.ADMIN, null, false));
        list.add(new Endpoint("审核申请", HttpMethod.PUT, "/api/adopt/review", Access.ADMIN,
                "{\"id\":1,\"status\":\"approved\"}", false));
        list.add(new Endpoint("删除申请", HttpMethod.DELETE, "/api/adopt/1", Access.ADMIN, null, false));
        list.add(new Endpoint("记录列表", HttpMethod.GET, "/api/record/list", Access.ADMIN, null, false));
        list.add(new Endpoint("记录详情", HttpMethod.GET, "/api/record/1", Access.ADMIN, null, false));
        list.add(new Endpoint("新增回访", HttpMethod.POST, "/api/record/followup", Access.ADMIN,
                "{\"recordId\":1,\"content\":\"ok\"}", false));
        list.add(new Endpoint("回访列表", HttpMethod.GET, "/api/record/followup/1", Access.ADMIN, null, false));
        list.add(new Endpoint("仪表盘", HttpMethod.GET, "/api/stats/dashboard", Access.ADMIN, null, false));
        list.add(new Endpoint("用户列表", HttpMethod.GET, "/api/users/list", Access.ADMIN, null, false));
        list.add(new Endpoint("删除用户", HttpMethod.POST, "/api/users/delete", Access.ADMIN, "{\"userId\":2}", false));
        list.add(new Endpoint("故事管理列表", HttpMethod.GET, "/api/adoption-story/admin-list", Access.ADMIN, null, false));
        list.add(new Endpoint("故事展示开关", HttpMethod.PUT, "/api/adoption-story/1/showcase?showcase=true", Access.ADMIN, null, false));
        list.add(new Endpoint("新增小常识", HttpMethod.POST, "/api/tip", Access.ADMIN, "{\"title\":\"t\",\"content\":\"c\"}", false));
        list.add(new Endpoint("更新小常识", HttpMethod.PUT, "/api/tip", Access.ADMIN, "{\"id\":1,\"title\":\"t\",\"content\":\"c\"}", false));
        list.add(new Endpoint("删除小常识", HttpMethod.DELETE, "/api/tip/1", Access.ADMIN, null, false));
        list.add(new Endpoint("更新须知", HttpMethod.PUT, "/api/guide", Access.ADMIN, "{\"title\":\"t\",\"content\":\"c\"}", false));
        list.add(new Endpoint("删除须知", HttpMethod.DELETE, "/api/guide/1", Access.ADMIN, null, false));
        list.add(new Endpoint("更新收容所", HttpMethod.PUT, "/api/shelter", Access.ADMIN, "{\"name\":\"s\"}", false));
        list.add(new Endpoint("清理孤儿文件", HttpMethod.POST, "/api/admin/cleanup/orphans", Access.ADMIN,
                "{\"password\":\"admin123\"}", false));
        list.add(new Endpoint("清理统计", HttpMethod.GET, "/api/admin/cleanup/stats", Access.ADMIN, null, false));
        list.add(new Endpoint("重置全部", HttpMethod.POST, "/api/admin/cleanup/reset-all", Access.ADMIN,
                "{\"password\":\"admin123\"}", false));
        list.add(new Endpoint("重新加载演示", HttpMethod.POST, "/api/admin/cleanup/reload-demo", Access.ADMIN, null, true));
        list.add(new Endpoint("重置业务", HttpMethod.POST, "/api/admin/cleanup/reset-business", Access.ADMIN,
                "{\"password\":\"admin123\"}", false));
        list.add(new Endpoint("重置演示", HttpMethod.POST, "/api/admin/cleanup/reset-demo", Access.ADMIN,
                "{\"password\":\"admin123\"}", false));
        list.add(new Endpoint("回访计划列表", HttpMethod.GET, "/api/admin/followup-plans", Access.ADMIN, null, false));
        list.add(new Endpoint("完成回访计划", HttpMethod.POST, "/api/admin/followup-plans/1/complete", Access.ADMIN,
                "{\"content\":\"回访良好\"}", false));
        list.add(new Endpoint("触发回访提醒", HttpMethod.POST, "/api/admin/followup-plans/run-reminders", Access.ADMIN, null, false));
        list.add(new Endpoint("运营看板", HttpMethod.GET, "/api/admin/trust/overview", Access.ADMIN, null, false));
        list.add(new Endpoint("实名审核列表", HttpMethod.GET, "/api/admin/real-name/requests", Access.ADMIN, null, false));
        list.add(new Endpoint("实名详情", HttpMethod.GET, "/api/admin/real-name/2", Access.ADMIN, null, false));
        list.add(new Endpoint("实名审核", HttpMethod.PUT, "/api/admin/real-name/2/review", Access.ADMIN,
                "{\"status\":\"verified\"}", false));
        list.add(new Endpoint("黑名单列表", HttpMethod.GET, "/api/admin/blacklist", Access.ADMIN, null, false));
        list.add(new Endpoint("加入黑名单", HttpMethod.POST, "/api/admin/blacklist", Access.ADMIN,
                "{\"userId\":2,\"reason\":\"测试\"}", false));
        list.add(new Endpoint("移出黑名单", HttpMethod.DELETE, "/api/admin/blacklist/1", Access.ADMIN, null, false));
        list.add(new Endpoint("审计日志", HttpMethod.GET, "/api/admin/audit-logs", Access.ADMIN, null, false));
        list.add(new Endpoint("登录日志", HttpMethod.GET, "/api/admin/login-logs", Access.ADMIN, null, false));
        list.add(new Endpoint("Outbox 列表", HttpMethod.GET, "/api/admin/outbox", Access.ADMIN, null, false));
        list.add(new Endpoint("Outbox 重试", HttpMethod.POST, "/api/admin/outbox/1/retry", Access.ADMIN, null, false));
        list.add(new Endpoint("数据导出", HttpMethod.GET, "/api/admin/export/pets", Access.ADMIN, null, false));
        list.add(new Endpoint("协议模板列表", HttpMethod.GET, "/api/admin/agreement-templates", Access.ADMIN, null, false));
        list.add(new Endpoint("新增协议模板", HttpMethod.POST, "/api/admin/agreement-templates", Access.ADMIN,
                "{\"version\":\"v2\",\"title\":\"t\",\"content\":\"c\"}", false));
        list.add(new Endpoint("探访预约列表", HttpMethod.GET, "/api/admin/visit-appointments", Access.ADMIN, null, false));
        list.add(new Endpoint("审核探访预约", HttpMethod.PUT, "/api/admin/visit-appointments/1/review", Access.ADMIN,
                "{\"status\":\"approved\"}", false));
        list.add(new Endpoint("导入模板下载", HttpMethod.GET, "/api/admin/import/templates/pets", Access.ADMIN, null, false));
        list.add(new Endpoint("导入宠物 CSV", HttpMethod.POST, "/api/admin/import/pets", Access.ADMIN, null, true));
        list.add(new Endpoint("导入领养记录 CSV", HttpMethod.POST, "/api/admin/import/records", Access.ADMIN, null, true));
        return list.stream();
    }

    @Test
    void 权限矩阵覆盖全部115个REST端点() {
        assertThat(endpoints().count()).isEqualTo(115);
    }

    static Stream<Arguments> matrix() {
        List<Arguments> args = new ArrayList<>();
        for (Endpoint e : endpoints().toList()) {
            args.add(Arguments.of(e, "anonymous", "anonymous"));
            args.add(Arguments.of(e, "user", "user"));
            args.add(Arguments.of(e, "admin", "admin"));
        }
        return args.stream();
    }

    private String tokenFor(String role) {
        if ("user".equals(role)) {
            return jwtUtil.generateToken(1L, "user", "user");
        }
        if ("admin".equals(role)) {
            return jwtUtil.generateToken(2L, "admin", "admin");
        }
        return null;
    }

    @ParameterizedTest(name = "{0} as {1}")
    @MethodSource("matrix")
    void 接口按角色返回预期权限结果(Endpoint endpoint, String actor, String role) throws Exception {
        MockHttpServletRequestBuilder builder;
        if (endpoint.multipartFile()) {
            String fileName = endpoint.path().contains("reload-demo") ? "demo.sql" : "test.jpg";
            String contentType = endpoint.path().contains("reload-demo") ? "application/sql" : "image/jpeg";
            byte[] content = endpoint.path().contains("reload-demo")
                    ? "SET NAMES utf8mb4;".getBytes() : JPEG;
            builder = multipart(endpoint.path()).file(new MockMultipartFile("file", fileName, contentType, content));
            if (endpoint.path().contains("reload-demo")) {
                builder.param("password", "admin123");
            }
            if (!endpoint.method().equals(HttpMethod.POST)) {
                builder.with(req -> { req.setMethod(endpoint.method().name()); return req; });
            }
        } else {
            builder = request(endpoint.method(), endpoint.path());
            if (endpoint.body() != null) {
                builder.contentType(MediaType.APPLICATION_JSON).content(endpoint.body());
            }
        }
        String token = tokenFor(role);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }

        MvcResult result = mockMvc.perform(builder).andReturn();
        int status = result.getResponse().getStatus();
        String responseBody = result.getResponse().getContentAsString();

        switch (endpoint.access()) {
            case PUBLIC -> assertThat(status)
                    .as("%s as %s body=%s", endpoint, actor, responseBody).isEqualTo(200);
            case AUTH -> {
                if ("anonymous".equals(actor)) {
                    assertThat(status).as("%s as %s should be rejected", endpoint, actor)
                            .isIn(401, 403);
                } else {
                    assertThat(status)
                            .as("%s as %s body=%s", endpoint, actor, responseBody).isEqualTo(200);
                }
            }
            case ADMIN -> {
                if ("anonymous".equals(actor)) {
                    assertThat(status).as("%s as %s should be rejected", endpoint, actor)
                            .isIn(401, 403);
                } else if ("user".equals(actor)) {
                    assertThat(status).as("%s as %s should be forbidden", endpoint, actor)
                            .isEqualTo(403);
                } else {
                    assertThat(status)
                            .as("%s as %s body=%s", endpoint, actor, responseBody).isEqualTo(200);
                }
            }
            default -> throw new IllegalStateException();
        }
    }
}
