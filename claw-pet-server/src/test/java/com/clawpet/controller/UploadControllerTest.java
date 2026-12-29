package com.clawpet.controller;

import com.clawpet.common.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class UploadControllerTest {

    @TempDir
    Path tempDir;

    private UploadController controller;

    @BeforeEach
    void setUp() {
        controller = new UploadController();
        ReflectionTestUtils.setField(controller, "uploadPath", tempDir.toString());
        controller.init();
    }

    private static byte[] imageBytes(String format, int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(img, format, out)).isTrue();
        return out.toByteArray();
    }

    @Test
    void 真实JPEG上传成功并使用UUID文件名() throws Exception {
        byte[] jpeg = imageBytes("jpg", 32, 24);
        MockMultipartFile file = new MockMultipartFile("file", "../../evil name.JPG", "image/jpeg", jpeg);

        Result<String> result = controller.uploadPetImage(file);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).startsWith("/profile/pet/").endsWith(".jpg");
        String filename = result.getData().substring("/profile/pet/".length());
        assertThat(filename).doesNotContain("..");
        Path saved = tempDir.resolve("pet").resolve(filename);
        assertThat(Files.exists(saved)).isTrue();
        assertThat(Files.size(saved)).isEqualTo(jpeg.length);
        try (var stream = Files.list(tempDir.resolve("pet"))) {
            assertThat(stream.count()).isEqualTo(1);
        }
    }

    @Test
    void 只有文件头没有图像数据的伪造JPEG被拒绝() throws Exception {
        byte[] fake = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("file", "fake.jpg", "image/jpeg", fake);

        Result<String> result = controller.uploadPetImage(file);

        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMessage()).contains("解析");
        assertThat(Files.exists(tempDir.resolve("pet"))).isFalse();
    }

    @Test
    void 头像超过2MB被拒绝() {
        byte[] oversized = new byte[2 * 1024 * 1024 + 1];
        oversized[0] = (byte) 0xFF;
        oversized[1] = (byte) 0xD8;
        oversized[2] = (byte) 0xFF;
        MockMultipartFile file = new MockMultipartFile("file", "big.jpg", "image/jpeg", oversized);

        Result<String> result = controller.uploadAvatar(file);

        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMessage()).contains("2MB");
    }

    @Test
    void 扩展名与真实格式不一致被拒绝() throws Exception {
        byte[] png = imageBytes("png", 16, 16);
        MockMultipartFile file = new MockMultipartFile("file", "fake.jpg", "image/jpeg", png);

        Result<String> result = controller.uploadPetImage(file);

        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMessage()).contains("PNG");
    }

    @Test
    void 单边超过10000像素的图片被拒绝() throws Exception {
        byte[] huge = imageBytes("png", 10001, 1);
        MockMultipartFile file = new MockMultipartFile("file", "huge.png", "image/png", huge);

        Result<String> result = controller.uploadPetImage(file);

        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMessage()).contains("尺寸过大");
    }

    @Test
    void WEBP校验RIFF与WEBP标识() {
        byte[] validWebp = new byte[]{'R', 'I', 'F', 'F', 20, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' ', 0, 0, 0, 0};
        MockMultipartFile good = new MockMultipartFile("file", "a.webp", "image/webp", validWebp);
        Result<String> ok = controller.uploadPetImage(good);
        assertThat(ok.getCode()).isEqualTo(200);
        assertThat(ok.getData()).endsWith(".webp");

        byte[] badWebp = "RIFFxxxxJUNKyyyyyyyyyyyy".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile bad = new MockMultipartFile("file", "b.webp", "image/webp", badWebp);
        assertThat(controller.uploadPetImage(bad).getCode()).isEqualTo(400);
    }

    @Test
    void 不支持的扩展名与MIME类型被拒绝() {
        MockMultipartFile txt = new MockMultipartFile("file", "a.txt", "text/plain",
                "hello".getBytes(StandardCharsets.UTF_8));
        assertThat(controller.uploadPetImage(txt).getCode()).isEqualTo(400);

        MockMultipartFile badMime = new MockMultipartFile("file", "a.jpg", "application/octet-stream",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 0, 0, 0, 0});
        assertThat(controller.uploadPetImage(badMime).getCode()).isEqualTo(400);
    }

    @Test
    void 支持PNG与GIF上传() throws Exception {
        byte[] png = imageBytes("png", 16, 16);
        Result<String> pngRes = controller.uploadPetImage(
                new MockMultipartFile("file", "a.png", "image/png", png));
        assertThat(pngRes.getCode()).isEqualTo(200);
        assertThat(pngRes.getData()).endsWith(".png");

        byte[] gif = imageBytes("gif", 16, 16);
        Result<String> gifRes = controller.uploadPetImage(
                new MockMultipartFile("file", "a.gif", "image/gif", gif));
        assertThat(gifRes.getCode()).isEqualTo(200);
        assertThat(gifRes.getData()).endsWith(".gif");

        try (var stream = Files.list(tempDir.resolve("pet"))) {
            assertThat(stream.map(p -> p.getFileName().toString()).toList())
                    .allMatch(n -> n.endsWith(".png") || n.endsWith(".gif"));
        }
    }
}
