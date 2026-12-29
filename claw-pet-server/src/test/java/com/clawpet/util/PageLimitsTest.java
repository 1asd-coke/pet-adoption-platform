package com.clawpet.util;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PageLimitsTest {

    @Test
    void 页码至少为一且每页数量限制在一到一百() {
        assertThat(PageLimits.page(0)).isEqualTo(1);
        assertThat(PageLimits.page(-5)).isEqualTo(1);
        assertThat(PageLimits.page(3)).isEqualTo(3);
        assertThat(PageLimits.size(0)).isEqualTo(1);
        assertThat(PageLimits.size(1000)).isEqualTo(PageLimits.MAX_SIZE);
        assertThat(PageLimits.size(20)).isEqualTo(20);
    }

    @Test
    void 上传路径绝对路径原样归一化相对路径解析为绝对路径() {
        Path absolute = UploadPathResolver.resolve("/tmp/clawpet-upload-test");
        assertThat(absolute.isAbsolute()).isTrue();
        assertThat(absolute.toString()).contains("clawpet-upload-test");

        Path relative = UploadPathResolver.resolve("upload");
        assertThat(relative.isAbsolute()).isTrue();
        assertThat(relative.endsWith("upload")).isTrue();
    }
}
