package com.clawpet.controller;

import com.clawpet.common.BusinessException;
import com.clawpet.common.Result;
import com.clawpet.service.ImportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** 管理端 CSV 数据导入：宠物档案、历史领养记录与模板下载 */
@RestController
@RequestMapping("/api/admin/import")
@PreAuthorize("hasRole('ADMIN')")
public class ImportController {

    private final ImportService importService;

    public ImportController(ImportService importService) {
        this.importService = importService;
    }

    @GetMapping("/templates/{type}")
    public ResponseEntity<byte[]> template(@PathVariable String type) {
        byte[] body = importService.template(type);
        String fileName = "pets".equalsIgnoreCase(type) ? "pets-template.csv" : "records-template.csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .body(body);
    }

    @PostMapping(value = "/pets", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Map<String, Object>> importPets(Authentication authentication,
                                                  @RequestParam("file") MultipartFile file) {
        Long adminId = (Long) authentication.getPrincipal();
        return Result.success("导入完成", importService.importPets(read(file), adminId));
    }

    @PostMapping(value = "/records", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Map<String, Object>> importRecords(Authentication authentication,
                                                     @RequestParam("file") MultipartFile file) {
        Long adminId = (Long) authentication.getPrincipal();
        return Result.success("导入完成", importService.importRecords(read(file), adminId));
    }

    private java.io.InputStream read(MultipartFile file) {
        if (file == null || file.isEmpty()) throw BusinessException.badRequest("请选择要导入的 CSV 文件");
        try {
            return file.getInputStream();
        } catch (IOException e) {
            throw BusinessException.badRequest("读取上传文件失败");
        }
    }
}
