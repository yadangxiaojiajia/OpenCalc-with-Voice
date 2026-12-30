package com.darkempire78.opencalculator.history

import com.google.gson.annotations.SerializedName

/** 历史记录存档：保存某一时刻完整的历史快照（含备注行）。 */
data class HistoryArchive(
    @SerializedName("name") var name: String,
    @SerializedName("savedAt") var savedAt: Long = System.currentTimeMillis(),
    @SerializedName("items") var items: List<History> = emptyList()
)
