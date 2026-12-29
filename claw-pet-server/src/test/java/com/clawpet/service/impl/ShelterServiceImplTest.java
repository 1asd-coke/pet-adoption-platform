package com.clawpet.service.impl;

import com.clawpet.entity.ShelterInfo;
import com.clawpet.mapper.ShelterInfoMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShelterServiceImplTest {

    @Mock
    private ShelterInfoMapper shelterMapper;

    private ShelterServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ShelterServiceImpl(shelterMapper);
    }

    @Test
    void 读取收容所信息() {
        ShelterInfo info = new ShelterInfo();
        info.setId(1L);
        info.setName("上海领养中心");
        when(shelterMapper.selectOne(null)).thenReturn(info);

        assertThat(service.get().getName()).isEqualTo("上海领养中心");
    }

    @Test
    void 已有记录时更新并复用主键() {
        ShelterInfo existing = new ShelterInfo();
        existing.setId(1L);
        when(shelterMapper.selectOne(null)).thenReturn(existing);
        ShelterInfo req = new ShelterInfo();
        req.setName("新名称");

        service.update(req);

        assertThat(req.getId()).isEqualTo(1L);
        verify(shelterMapper).updateById(req);
    }

    @Test
    void 无记录时新增() {
        when(shelterMapper.selectOne(null)).thenReturn(null);
        ShelterInfo req = new ShelterInfo();
        req.setName("新名称");

        service.update(req);

        verify(shelterMapper).insert(req);
    }
}
