package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.PetCategory;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.PetCategoryMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.AuditService;
import com.clawpet.service.PetService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ImportServiceImplTest {

    @Mock private PetService petService;
    @Mock private PetInfoMapper petInfoMapper;
    @Mock private PetCategoryMapper categoryMapper;
    @Mock private UserMapper userMapper;
    @Mock private AdoptRecordMapper recordMapper;
    @Mock private AuditService auditService;

    private ImportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ImportServiceImpl(petService, petInfoMapper, categoryMapper, userMapper,
                recordMapper, auditService);
    }

    private ByteArrayInputStream csv(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void 导入宠物逐行校验并统计失败行() {
        PetCategory cat = new PetCategory();
        cat.setId(1L);
        cat.setName("猫咪");
        cat.setStatus("active");
        when(categoryMapper.selectOne(any())).thenReturn(cat, (PetCategory) null);
        when(categoryMapper.selectById(1L)).thenReturn(cat);

        String text = "名称,分类,品种,年龄,性别,体重,健康状况,疫苗情况,描述\n"
                + "小橘,猫咪,橘猫,1岁,公,4kg,健康,已接种,亲人\n"
                + "坏数据,不存在分类,橘猫,1岁,公,4kg,健康,已接种,test\n"
                + "小灰,1,英短,2岁,female,5kg,recovering,vaccinating,\n";
        Map<String, Object> result = service.importPets(csv(text), 1L);

        assertThat(result.get("total")).isEqualTo(3);
        assertThat(result.get("success")).isEqualTo(2);
        assertThat(result.get("failed")).isEqualTo(1);
        assertThat((List<?>) result.get("errors")).hasSize(1);
        ArgumentCaptor<PetInfo> captor = ArgumentCaptor.forClass(PetInfo.class);
        verify(petService, org.mockito.Mockito.times(2)).create(captor.capture());
        PetInfo first = captor.getAllValues().get(0);
        assertThat(first.getName()).isEqualTo("小橘");
        assertThat(first.getGender()).isEqualTo("male");
        assertThat(first.getHealthStatus()).isEqualTo("healthy");
        assertThat(first.getVaccineStatus()).isEqualTo("vaccinated");
        assertThat(first.getStatus()).isEqualTo("available");
        assertThat(first.getPublishUserId()).isEqualTo(1L);
        verify(auditService).record(eq("IMPORT_PETS"), eq("PET_INFO"), any(), any(), any());
    }

    @Test
    void 导入宠物缺少表头或文件过大被拒绝() {
        assertThatThrownBy(() -> service.importPets(csv("breed,age\n布偶,2岁\n"), 1L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("name");
        String big = "name\n" + "a".repeat(2 * 1024 * 1024 + 10);
        assertThatThrownBy(() -> service.importPets(csv(big), 1L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("2MB");
        verify(petService, never()).create(any(PetInfo.class));
    }

    @Test
    void 导入历史领养记录并更新宠物状态() {
        User user = new User();
        user.setId(2L);
        user.setUsername("user");
        when(userMapper.selectOne(any())).thenReturn(user, (User) null);
        PetInfo pet = new PetInfo();
        pet.setId(9L);
        pet.setName("奶糖");
        pet.setStatus("available");
        when(petInfoMapper.selectList(any())).thenReturn(List.of(pet));

        String text = "用户名,宠物名称,领养时间,回访状态\n"
                + "user,奶糖,2026-01-01 10:00:00,done\n"
                + "missing,奶糖,2026-01-01,\n";
        Map<String, Object> result = service.importRecords(csv(text), 1L);

        assertThat(result.get("total")).isEqualTo(2);
        assertThat(result.get("success")).isEqualTo(1);
        ArgumentCaptor<AdoptRecord> captor = ArgumentCaptor.forClass(AdoptRecord.class);
        verify(recordMapper).insert(captor.capture());
        AdoptRecord rec = captor.getValue();
        assertThat(rec.getPetId()).isEqualTo(9L);
        assertThat(rec.getUserId()).isEqualTo(2L);
        assertThat(rec.getAdoptTime()).isEqualTo(LocalDateTime.of(2026, 1, 1, 10, 0));
        assertThat(rec.getFollowupStatus()).isEqualTo("done");
        assertThat(pet.getStatus()).isEqualTo("adopted");
        verify(petInfoMapper).updateById(pet);
    }

    @Test
    void 导入记录校验宠物重名与时间格式() {
        User user = new User();
        user.setId(2L);
        when(userMapper.selectOne(any())).thenReturn(user);
        PetInfo p1 = new PetInfo();
        p1.setId(1L);
        p1.setName("重名");
        PetInfo p2 = new PetInfo();
        p2.setId(2L);
        p2.setName("重名");
        when(petInfoMapper.selectList(any())).thenReturn(List.of(p1, p2));

        Map<String, Object> dup = service.importRecords(csv("username,petName\nuser,重名\n"), 1L);
        assertThat(dup.get("failed")).isEqualTo(1);
        assertThat(((List<?>) dup.get("errors")).get(0).toString()).contains("同名");

        when(petInfoMapper.selectList(any())).thenReturn(List.of(p1));
        Map<String, Object> badTime = service.importRecords(
                csv("username,petName,adoptTime\nuser,重名,not-a-date\n"), 1L);
        assertThat(badTime.get("failed")).isEqualTo(1);
        assertThat(((List<?>) badTime.get("errors")).get(0).toString()).contains("时间格式");
        verify(recordMapper, never()).insert(any(AdoptRecord.class));
    }

    @Test
    void 模板包含BOM与表头且拒绝未知类型() {
        byte[] pets = service.template("pets");
        assertThat(pets[0] & 0xFF).isEqualTo(0xEF);
        assertThat(new String(pets, StandardCharsets.UTF_8)).contains("name,category,breed");
        byte[] records = service.template("records");
        assertThat(new String(records, StandardCharsets.UTF_8)).contains("username,petName,adoptTime");
        assertThatThrownBy(() -> service.template("unknown"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("不支持");
    }

    @Test
    void 空文件被拒绝() {
        assertThatThrownBy(() -> service.importPets(csv(""), 1L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("为空");
        verify(auditService, never()).record(anyString(), anyString(), any(), any(), any());
    }
}
