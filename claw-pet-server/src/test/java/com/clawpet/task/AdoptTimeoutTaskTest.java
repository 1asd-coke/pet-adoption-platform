package com.clawpet.task;

import com.clawpet.service.AdoptService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdoptTimeoutTaskTest {

    @Mock
    private AdoptService adoptService;

    @Test
    void 定时任务按配置天数释放超时申请() {
        AdoptTimeoutTask task = new AdoptTimeoutTask(adoptService);
        ReflectionTestUtils.setField(task, "timeoutDays", 7);
        when(adoptService.expirePending(7)).thenReturn(2);

        task.expirePendingApplications();

        verify(adoptService).expirePending(7);
    }
}
