package com.clawpet.service;

public interface ExportService {
    /** 导出指定类型数据为 CSV（UTF-8 BOM，含脱敏） */
    byte[] exportCsv(String type);
}
