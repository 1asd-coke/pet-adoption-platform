package com.clawpet.service;

import java.io.InputStream;
import java.util.Map;

public interface ImportService {
    Map<String, Object> importPets(InputStream in, Long operatorId);

    Map<String, Object> importRecords(InputStream in, Long operatorId);

    byte[] template(String type);
}
