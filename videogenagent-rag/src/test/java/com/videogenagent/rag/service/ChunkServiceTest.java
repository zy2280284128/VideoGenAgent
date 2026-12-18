package com.videogenagent.rag.service;

import com.videogenagent.rag.config.RagProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ChunkService} 切分策略单元测试：定长窗口 + 重叠兜底 + 空输入防护。
 * 作为后端测试骨架的示范，后续检索 / 解析 / 校准逻辑按此模式补测。
 */
class ChunkServiceTest {

    private RagProperties props;
    private ChunkService chunkService;

    @BeforeEach
    void setUp() {
        props = new RagProperties();
        props.getChunk().setSize(10);
        props.getChunk().setOverlap(2);
        chunkService = new ChunkService(props);
    }

    @Test
    void blankOrNull_returnsEmpty() {
        assertThat(chunkService.chunk(null)).isEmpty();
        assertThat(chunkService.chunk("   ")).isEmpty();
        assertThat(chunkService.chunk("")).isEmpty();
    }

    @Test
    void longText_splitsIntoBoundedChunks() {
        String text = "012345678901234567890123456789";
        List<String> chunks = chunkService.chunk(text);

        assertThat(chunks).isNotEmpty();
        for (String chunk : chunks) {
            assertThat(chunk.length()).isLessThanOrEqualTo(10);
        }
        // 所有片段拼回后覆盖原文（重叠部分重复计入）
        String joined = String.join("", chunks);
        assertThat(joined).contains(text.substring(0, 10));
    }

    @Test
    void shortText_producesSingleChunk() {
        List<String> chunks = chunkService.chunk("短文本");
        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0)).isEqualTo("短文本");
    }
}
