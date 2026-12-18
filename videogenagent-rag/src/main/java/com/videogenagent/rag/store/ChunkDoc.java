package com.videogenagent.rag.store;

import java.util.List;

/**
 * 一条待入库的切片文档（向量 + 元数据），与底层向量库无关。
 *
 * @param bizType    业务类型过滤（character / script…）
 * @param refId      关联业务实体 ID
 * @param title      片段标题
 * @param content    切片正文
 * @param chunkIndex 片段在原文中的序号（从 0 开始）
 * @param vector     嵌入向量（bge-m3 = 1024 维）
 */
public record ChunkDoc(String bizType, String refId, String title,
                       String content, Integer chunkIndex, List<Double> vector) {
}
