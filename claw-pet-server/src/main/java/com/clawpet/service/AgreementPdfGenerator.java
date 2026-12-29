package com.clawpet.service;

import com.clawpet.entity.AdoptionAgreement;
import com.clawpet.entity.AgreementTemplate;
import com.clawpet.util.UploadPathResolver;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfWriter;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/** 领养协议 PDF 生成器：将协议正文、签署人与内容哈希写入 PDF 并保存到 upload/agreement */
@Component
public class AgreementPdfGenerator {

    private static final Logger log = LoggerFactory.getLogger(AgreementPdfGenerator.class);

    @Value("${upload.path:./upload}")
    private String uploadPath;

    @Value("${app.agreement.font-path:}")
    private String configuredFontPath;

    private Path agreementDir;

    @PostConstruct
    public void init() {
        Path upload = UploadPathResolver.resolveAndCreate(uploadPath);
        agreementDir = upload.resolve("agreement");
        try {
            Files.createDirectories(agreementDir);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建协议存档目录: " + agreementDir, e);
        }
    }

    public String generatePdf(AdoptionAgreement agreement, AgreementTemplate template) {
        String filename = "agreement-" + agreement.getApplicationId() + "-" + UUID.randomUUID() + ".pdf";
        Path target = agreementDir.resolve(filename);
        try {
            byte[] pdf = buildPdf(agreement, template);
            Files.write(target, pdf);
            return "/profile/agreement/" + filename;
        } catch (Exception e) {
            log.error("生成领养协议 PDF 失败 applicationId={}", agreement.getApplicationId(), e);
            throw new IllegalStateException("协议 PDF 生成失败，请稍后重试");
        }
    }

    byte[] buildPdf(AdoptionAgreement agreement, AgreementTemplate template) throws Exception {
        BaseFont baseFont = resolveBaseFont();
        Font titleFont = new Font(baseFont, 20, Font.BOLD);
        Font bodyFont = new Font(baseFont, 11, Font.NORMAL);
        Font smallFont = new Font(baseFont, 9, Font.NORMAL, new Color(110, 110, 110));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 56, 56, 64, 64);
        PdfWriter.getInstance(document, out);
        document.open();
        Paragraph title = new Paragraph(template.getTitle(), titleFont);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(8);
        document.add(title);
        document.add(new Paragraph("协议版本：" + template.getVersion()
                + "    申请编号：#" + agreement.getApplicationId(), smallFont));
        document.add(new Paragraph(" ", bodyFont));
        String content = template.getContent() == null ? "" : template.getContent();
        for (String line : content.split("\n", -1)) {
            document.add(new Paragraph(line.isEmpty() ? " " : line, bodyFont));
        }
        document.add(new Paragraph(" ", bodyFont));
        String signedAt = agreement.getSignedAt() == null ? ""
                : agreement.getSignedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        document.add(new Paragraph("签署人：" + agreement.getSignedName(), bodyFont));
        document.add(new Paragraph("签署时间：" + signedAt, bodyFont));
        document.add(new Paragraph("协议内容 SHA-256：" + agreement.getContentHash(), smallFont));
        document.add(new Paragraph("签署 IP/UA 摘要已随电子签署记录一并留存；本 PDF 由 Claw Pet 系统自动生成。", smallFont));
        document.close();
        return out.toByteArray();
    }

    private BaseFont resolveBaseFont() {
        List<String> candidates = new java.util.ArrayList<>();
        if (configuredFontPath != null && !configuredFontPath.isBlank()) {
            candidates.add(configuredFontPath.trim());
        }
        candidates.add("C:/Windows/Fonts/simhei.ttf");
        candidates.add("C:/Windows/Fonts/msyh.ttc");
        candidates.add("/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc");
        candidates.add("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc");
        candidates.add("/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc");
        for (String candidate : candidates) {
            try {
                String path = candidate;
                if (path.endsWith(".ttc") && !path.contains(",")) path = path + ",0";
                Path fsPath = Path.of(path.contains(",") ? path.substring(0, path.indexOf(',')) : path);
                if (!Files.exists(fsPath)) continue;
                return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            } catch (Exception e) {
                log.warn("加载协议 PDF 字体失败: {}", candidate);
            }
        }
        try {
            return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        } catch (Exception e) {
            throw new IllegalStateException("无法初始化 PDF 字体", e);
        }
    }
}
