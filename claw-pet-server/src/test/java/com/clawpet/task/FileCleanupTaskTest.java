package com.clawpet.task;

import com.clawpet.entity.FollowupRecord;
import com.clawpet.entity.PetImage;
import com.clawpet.entity.ShelterInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.FollowupRecordMapper;
import com.clawpet.mapper.PetImageMapper;
import com.clawpet.mapper.ShelterInfoMapper;
import com.clawpet.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileCleanupTaskTest {

    @Mock
    private PetImageMapper petImageMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private ShelterInfoMapper shelterInfoMapper;
    @Mock
    private FollowupRecordMapper followupRecordMapper;

    @TempDir
    Path tempDir;

    private FileCleanupTask task;

    private Path createFile(String dir, String name, boolean old) throws IOException {
        Path parent = Files.createDirectories(tempDir.resolve(dir));
        Path file = parent.resolve(name);
        Files.writeString(file, "content-" + name);
        if (old) {
            Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(10, ChronoUnit.DAYS)));
        }
        return file;
    }

    private void stubReferences() {
        PetImage image = new PetImage();
        image.setUrl("/profile/pet/keep.jpg");
        when(petImageMapper.selectList(any())).thenReturn(List.of(image));
        User user = new User();
        user.setAvatar("/profile/avatar/keep.jpg");
        when(userMapper.selectList(any())).thenReturn(List.of(user));
        ShelterInfo shelter = new ShelterInfo();
        shelter.setImage("/profile/pet/shelter.jpg");
        when(shelterInfoMapper.selectList(any())).thenReturn(List.of(shelter));
        FollowupRecord followup = new FollowupRecord();
        followup.setImages("[\"/profile/pet/fu.jpg\",\"/profile/avatar/fu2.jpg\"]");
        when(followupRecordMapper.selectList(any())).thenReturn(List.of(followup));
    }

    @BeforeEach
    void setUp() throws IOException {
        task = new FileCleanupTask(petImageMapper, userMapper, shelterInfoMapper, followupRecordMapper);
        ReflectionTestUtils.setField(task, "uploadPath", tempDir.toString());
        ReflectionTestUtils.setField(task, "gracePeriodDays", 7L);
        ReflectionTestUtils.setField(task, "enabled", true);
        createFile("pet", "keep.jpg", true);
        createFile("pet", "orphan.jpg", true);
        createFile("pet", "new.jpg", false);
        createFile("pet", ".gitkeep", true);
        createFile("pet", "README.txt", true);
        createFile("avatar", "keep.jpg", true);
        createFile("avatar", "orphan.jpg", true);
        Files.createDirectories(tempDir.resolve("pet").resolve("subdir"));
    }

    @Test
    void 预演只列出超过宽限期的孤儿文件不删除() {
        stubReferences();

        FileCleanupTask.CleanupResult result = task.cleanupNow(true);

        assertThat(result.skipped).isFalse();
        assertThat(result.deletedCount).isEqualTo(2);
        assertThat(result.files).containsExactlyInAnyOrder(
                "/profile/pet/orphan.jpg", "/profile/avatar/orphan.jpg");
        assertThat(tempDir.resolve("pet/orphan.jpg")).exists();
        assertThat(tempDir.resolve("avatar/orphan.jpg")).exists();
    }

    @Test
    void 正式清理删除孤儿文件并保留引用文件与新文件() {
        stubReferences();

        FileCleanupTask.CleanupResult result = task.cleanupNow(false);

        assertThat(result.skipped).isFalse();
        assertThat(result.deletedCount).isEqualTo(2);
        assertThat(result.freedBytes).isGreaterThan(0);
        assertThat(tempDir.resolve("pet/orphan.jpg")).doesNotExist();
        assertThat(tempDir.resolve("avatar/orphan.jpg")).doesNotExist();
        assertThat(tempDir.resolve("pet/keep.jpg")).exists();
        assertThat(tempDir.resolve("pet/new.jpg")).exists();
        assertThat(tempDir.resolve("avatar/keep.jpg")).exists();
        assertThat(tempDir.resolve("pet/README.txt")).exists();
        assertThat(tempDir.resolve("pet/.gitkeep")).exists();
    }

    @Test
    void 数据库无任何引用时安全阀中止清理() {
        when(petImageMapper.selectList(any())).thenReturn(List.of());
        when(userMapper.selectList(any())).thenReturn(List.of());
        when(shelterInfoMapper.selectList(any())).thenReturn(List.of());
        when(followupRecordMapper.selectList(any())).thenReturn(List.of());

        FileCleanupTask.CleanupResult result = task.cleanupNow(false);

        assertThat(result.skipped).isTrue();
        assertThat(result.deletedCount).isZero();
        assertThat(tempDir.resolve("pet/orphan.jpg")).exists();

        FileCleanupTask.CleanupResult dryRun = task.cleanupNow(true);
        assertThat(dryRun.skipped).isFalse();
        assertThat(dryRun.deletedCount).isEqualTo(4);
    }

    @Test
    void 禁用时跳过定时与手动清理() {
        ReflectionTestUtils.setField(task, "enabled", false);

        task.scheduledCleanup();
        FileCleanupTask.CleanupResult result = task.cleanupNow(false);

        assertThat(result.skipped).isTrue();
        assertThat(tempDir.resolve("pet/orphan.jpg")).exists();
    }

    @Test
    void 统计返回文件数量大小与孤儿数量() {
        stubReferences();

        FileCleanupTask.CleanupStats stats = task.getStats();

        assertThat(stats.orphanCount).isEqualTo(3);
        assertThat(stats.petOrphanCount).isEqualTo(2);
        assertThat(stats.avatarOrphanCount).isEqualTo(1);
        assertThat(stats.totalFiles).isEqualTo(6);
        assertThat(stats.totalBytes).isGreaterThan(0);
        assertThat(stats.petBytes).isGreaterThan(0);
        assertThat(stats.avatarBytes).isGreaterThan(0);
    }

    @Test
    void 目录不存在时统计与清理返回零值() {
        ReflectionTestUtils.setField(task, "uploadPath", tempDir.resolve("missing").toString());
        when(petImageMapper.selectList(any())).thenReturn(List.of());
        when(userMapper.selectList(any())).thenReturn(List.of());
        when(shelterInfoMapper.selectList(any())).thenReturn(List.of());
        when(followupRecordMapper.selectList(any())).thenReturn(List.of());

        FileCleanupTask.CleanupStats stats = task.getStats();
        FileCleanupTask.CleanupResult result = task.cleanupNow(true);

        assertThat(stats.orphanCount).isZero();
        assertThat(stats.totalFiles).isZero();
        assertThat(result.deletedCount).isZero();
        assertThat(result.skipped).isFalse();
    }
}
