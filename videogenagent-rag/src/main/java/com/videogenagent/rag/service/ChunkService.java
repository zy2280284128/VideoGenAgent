package com.videogenagent.rag.service;

import com.videogenagent.rag.config.RagProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 文档切分（Chunking）：RAG  ingestion 环节基础组件。
 *
 * <p>按固定长度 + 重叠窗口切分长文本，重叠部分避免关键语义被边界切断。
 * 真实工程中可替换为按句子/段落/语义切分，或接入专用切块器。</p>
 */
@Component
@RequiredArgsConstructor
public class ChunkService {

    private final RagProperties props;

    /** 把长文本切为多个片段，返回与原顺序一致的片段列表 */
    public List<String> chunk(String content) {
        List<String> out = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return out;
        }
        String text = content.strip();
        int size = Math.max(1, props.getChunk().getSize());
        int overlap = Math.min(props.getChunk().getOverlap(), size - 1);
        int step = size - overlap;

        for (int i = 0; i < text.length(); i += step) {
            int end = Math.min(i + size, text.length());
            out.add(text.substring(i, end));
            if (end == text.length()) {
                break;
            }
        }
        return out;
    }
}
