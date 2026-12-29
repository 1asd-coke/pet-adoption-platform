package com.clawpet.controller;

import com.clawpet.common.Result;
import com.clawpet.util.UploadPathResolver;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * 文件上传控制器 - 上传宠物图片和用户头像，含三级安全校验
 */
@RestController
@RequestMapping("/api/upload")
public class UploadController {

    private static final Logger log = LoggerFactory.getLogger(UploadController.class);

    @Value("${upload.path:./upload}")
    private String uploadPath;

    private String absoluteUploadPath;

    // ========== 三级校验常量 ==========

    /** 允许的后缀名 */
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "gif", "webp", "bmp"
    );

    /** 允许的 MIME Type */
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp"
    );

    /** 魔数签名: 格式 -> 可能的文件头字节列表 */
    private static final Map<String, List<byte[]>> MAGIC_SIGNATURES = new LinkedHashMap<>();
    static {
        MAGIC_SIGNATURES.put("jpg",  List.of(new byte[]{(byte)0xFF, (byte)0xD8, (byte)0xFF}));
        MAGIC_SIGNATURES.put("jpeg", List.of(new byte[]{(byte)0xFF, (byte)0xD8, (byte)0xFF}));
        MAGIC_SIGNATURES.put("png",  List.of(new byte[]{(byte)0x89, 0x50, 0x4E, 0x47}));
        MAGIC_SIGNATURES.put("gif",  List.of(new byte[]{0x47, 0x49, 0x46, 0x38}));
        MAGIC_SIGNATURES.put("webp", List.of(new byte[]{0x52, 0x49, 0x46, 0x46}));
        MAGIC_SIGNATURES.put("bmp",  List.of(new byte[]{0x42, 0x4D}));
    }

    /** 根据魔数反推实际格式 */
    private static final Map<String, String> MAGIC_TO_EXT = new LinkedHashMap<>();
    static {
        MAGIC_TO_EXT.put("jpg", "jpg");
        MAGIC_TO_EXT.put("png", "png");
        MAGIC_TO_EXT.put("gif", "gif");
        MAGIC_TO_EXT.put("webp", "webp");
        MAGIC_TO_EXT.put("bmp", "bmp");
    }

    /** 单张宠物/收容所图片大小上限 */
    private static final long MAX_PET_IMAGE_BYTES = 10L * 1024 * 1024;
    /** 头像大小上限 */
    private static final long MAX_AVATAR_BYTES = 2L * 1024 * 1024;
    /** 图片最大单边像素与总像素（防解压炸弹/超大图耗尽内存） */
    private static final int MAX_IMAGE_DIMENSION = 10000;
    private static final long MAX_IMAGE_PIXELS = 25_000_000L;

    /** 初始化上传目录的绝对路径 */
    @PostConstruct
    public void init() {
        absoluteUploadPath = UploadPathResolver.resolveAndCreate(uploadPath).toString();
        log.info("上传目录: {}", absoluteUploadPath);
    }

    /** 上传宠物图片，返回可访问的 URL */
    @PostMapping("/pet-image")
    public Result<String> uploadPetImage(@RequestParam("file") MultipartFile file) {
        return uploadFile(file, absoluteUploadPath + "/pet/", "/profile/pet/", MAX_PET_IMAGE_BYTES, "10MB");
    }

    /** 上传用户头像，返回可访问的 URL */
    @PostMapping("/avatar")
    public Result<String> uploadAvatar(@RequestParam("file") MultipartFile file) {
        return uploadFile(file, absoluteUploadPath + "/avatar/", "/profile/avatar/", MAX_AVATAR_BYTES, "2MB");
    }

    // ======================== 核心上传方法 ========================

    private Result<String> uploadFile(MultipartFile file, String dir, String urlPrefix,
                                      long maxBytes, String maxLabel) {
        if (file.isEmpty()) {
            return Result.badRequest("文件为空");
        }
        if (file.getSize() > maxBytes) {
            return Result.badRequest("图片大小不能超过 " + maxLabel);
        }

        // ——— 第一级：扩展名校验 ———
        String originalFilename = file.getOriginalFilename();
        String ext = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf(".") + 1).toLowerCase();
        }
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            return Result.badRequest("不支持的文件格式，仅支持 JPG/PNG/GIF/WEBP/BMP");
        }

        // ——— 第二级：MIME Type 校验 ———
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_MIME_TYPES.contains(contentType.toLowerCase())) {
            return Result.badRequest("文件类型不合法，仅允许上传图片文件");
        }

        // ——— 第三级：Magic Number（文件头魔数）校验 ———
        try {
            Result<String> magicResult = validateMagicNumber(file, ext);
            if (magicResult != null) return magicResult;
        } catch (IOException e) {
            return Result.error(500, "文件读取失败, 无法完成安全校验");
        }

        // ——— 第四级：图片结构与尺寸校验（防伪造图片/解压炸弹） ———
        Result<String> contentResult = validateImageContent(file, ext);
        if (contentResult != null) return contentResult;

        // ——— 通过校验，保存文件 ———
        File uploadDir = new File(dir);
        if (!uploadDir.exists()) {
            uploadDir.mkdirs();
        }

        String suffix = "." + ext;
        if (ext.isEmpty() && originalFilename != null && originalFilename.contains(".")) {
            suffix = originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        String filename = UUID.randomUUID().toString() + suffix;

        try {
            file.transferTo(new File(uploadDir, filename));
            String url = urlPrefix + filename;
            return Result.success(url);
        } catch (IOException e) {
            log.error("文件保存失败", e);
            return Result.error(500, "上传失败，请稍后重试");
        }
    }

    /**
     * 第三级：Magic Number 校验
     * 读取文件头前 8 字节，与实际扩展名对应的魔数比对
     */
    private Result<String> validateMagicNumber(MultipartFile file, String ext) throws IOException {
        List<byte[]> signatures = MAGIC_SIGNATURES.get(ext);
        if (signatures == null || signatures.isEmpty()) {
            return Result.badRequest("无法识别的文件格式");
        }

        byte[] fileHeader;
        try (InputStream is = file.getInputStream()) {
            fileHeader = is.readNBytes(8);
        }

        boolean match = false;
        for (byte[] sig : signatures) {
            if (fileHeader.length >= sig.length) {
                boolean sigMatch = true;
                for (int i = 0; i < sig.length; i++) {
                    if (fileHeader[i] != sig[i]) {
                        sigMatch = false;
                        break;
                    }
                }
                if (sigMatch) {
                    match = true;
                    break;
                }
            }
        }

        if (!match) {
            // 实际检测一下文件魔数，告诉用户真实格式
            String realType = detectRealType(fileHeader);
            if (realType != null && !realType.equalsIgnoreCase(ext)) {
                return Result.badRequest("文件实际是 " + realType.toUpperCase() + " 格式，但扩展名是 " + ext + "。请将文件另存为 " + realType + " 格式后再上传");
            }
            return Result.badRequest("文件格式无法识别，请确认是 JPG/PNG/GIF/WEBP/BMP 图片");
        }
        return null;
    }

    /**
     * 第四级：校验图片可解析且尺寸在安全范围内。
     * WEBP 在标准 JDK 无 ImageIO 解码器，改为校验 RIFF/WEBP 结构头；其余格式用 ImageIO 读取尺寸。
     */
    private Result<String> validateImageContent(MultipartFile file, String ext) {
        try {
            if ("webp".equals(ext)) {
                byte[] header = new byte[12];
                try (InputStream is = file.getInputStream()) {
                    if (is.readNBytes(header, 0, 12) < 12) {
                        return Result.badRequest("文件格式无法识别，请确认是有效的 WEBP 图片");
                    }
                }
                if (header[0] != 'R' || header[1] != 'I' || header[2] != 'F' || header[3] != 'F'
                        || header[8] != 'W' || header[9] != 'E' || header[10] != 'B' || header[11] != 'P') {
                    return Result.badRequest("文件格式无法识别，请确认是有效的 WEBP 图片");
                }
                return null;
            }
            try (InputStream is = file.getInputStream();
                 ImageInputStream iis = ImageIO.createImageInputStream(is)) {
                if (iis == null) {
                    return Result.badRequest("图片解析失败，请更换图片后重试");
                }
                Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
                if (!readers.hasNext()) {
                    return Result.badRequest("图片解析失败，请确认文件是有效的 JPG/PNG/GIF/BMP 图片");
                }
                ImageReader reader = readers.next();
                try {
                    reader.setInput(iis, true, true);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    if (width <= 0 || height <= 0) {
                        return Result.badRequest("图片尺寸无效");
                    }
                    if (width > MAX_IMAGE_DIMENSION || height > MAX_IMAGE_DIMENSION
                            || (long) width * height > MAX_IMAGE_PIXELS) {
                        return Result.badRequest("图片尺寸过大（单边不超过 10000 像素，总像素不超过 2500 万）");
                    }
                } finally {
                    reader.dispose();
                }
            }
            return null;
        } catch (IOException | RuntimeException e) {
            log.warn("图片内容校验失败: {}", e.getMessage());
            return Result.badRequest("图片解析失败，请更换图片后重试");
        }
    }

    /** 通过文件头反推真实格式 */
    private String detectRealType(byte[] header) {
        if (header == null || header.length < 3) return null;
        for (Map.Entry<String, String> e : MAGIC_TO_EXT.entrySet()) {
            List<byte[]> sigs = MAGIC_SIGNATURES.get(e.getKey());
            if (sigs == null) continue;
            for (byte[] sig : sigs) {
                if (header.length < sig.length) continue;
                boolean match = true;
                for (int i = 0; i < sig.length; i++) {
                    if (header[i] != sig[i]) { match = false; break; }
                }
                if (match) return e.getValue();
            }
        }
        return null;
    }
}
