"""文本清洗：Pandas 去空 / 去重 / 空白规范化 / 长度过滤，供入库前清洗管线使用。"""
from __future__ import annotations

import re
from typing import List, Tuple

import pandas as pd

_WS = re.compile(r"\s+")


def clean_text(text: str) -> str:
    if text is None:
        return ""
    t = str(text).replace("\u3000", " ")
    t = _WS.sub(" ", t).strip()
    return t


def clean_texts(texts: List[str], min_len: int = 1) -> Tuple[List[str], int]:
    """返回 (清洗后文本, 被剔除条数)。"""
    df = pd.DataFrame({"text": texts})
    df["text"] = df["text"].astype(str).map(clean_text)
    before = len(df)
    df = df[df["text"].str.len() >= min_len]
    df = df.drop_duplicates(subset=["text"])
    removed = before - len(df)
    return df["text"].tolist(), removed
