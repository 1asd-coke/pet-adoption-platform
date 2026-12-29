package com.clawpet.service;

import com.clawpet.entity.AdoptEvent;
import com.clawpet.mapper.AdoptEventMapper;
import org.springframework.stereotype.Service;

/**
 * 领养事件日志服务：记录状态机关键流转，随业务事务一起提交/回滚。
 */
@Service
public class AdoptEventService {

    private final AdoptEventMapper eventMapper;

    public AdoptEventService(AdoptEventMapper eventMapper) {
        this.eventMapper = eventMapper;
    }

    public void record(Long applicationId, Long petId, Long userId, String eventType,
                       String fromStatus, String toStatus, Long operatorId, String note) {
        AdoptEvent event = new AdoptEvent();
        event.setApplicationId(applicationId);
        event.setPetId(petId);
        event.setUserId(userId);
        event.setEventType(eventType);
        event.setFromStatus(fromStatus);
        event.setToStatus(toStatus);
        event.setOperatorId(operatorId);
        event.setNote(note == null ? "" : note);
        eventMapper.insert(event);
    }
}
