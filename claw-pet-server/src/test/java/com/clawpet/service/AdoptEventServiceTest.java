package com.clawpet.service;

import com.clawpet.entity.AdoptEvent;
import com.clawpet.mapper.AdoptEventMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AdoptEventServiceTest {

    @Mock
    private AdoptEventMapper eventMapper;

    @Test
    void 记录状态流转事件时补空备注() {
        AdoptEventService service = new AdoptEventService(eventMapper);

        service.record(10L, 1L, 2L, "APPROVED", "pending", "approved", 1L, null);

        ArgumentCaptor<AdoptEvent> captor = ArgumentCaptor.forClass(AdoptEvent.class);
        verify(eventMapper).insert(captor.capture());
        AdoptEvent event = captor.getValue();
        assertThat(event.getApplicationId()).isEqualTo(10L);
        assertThat(event.getPetId()).isEqualTo(1L);
        assertThat(event.getUserId()).isEqualTo(2L);
        assertThat(event.getEventType()).isEqualTo("APPROVED");
        assertThat(event.getFromStatus()).isEqualTo("pending");
        assertThat(event.getToStatus()).isEqualTo("approved");
        assertThat(event.getOperatorId()).isEqualTo(1L);
        assertThat(event.getNote()).isEmpty();
    }
}
