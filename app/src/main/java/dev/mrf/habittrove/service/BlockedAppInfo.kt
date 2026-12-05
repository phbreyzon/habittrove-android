package dev.mrf.habittrove.service

data class BlockedCustomCost(
    val icon: String,
    val amount: Int,
)

data class BlockedAppInfo(
    val packageName: String,
    val appName: String,
    val rewardName: String,
    val coinCost: Int,
    val customCosts: List<BlockedCustomCost>,
    val darkTheme: Boolean,
    val dynamicColor: Boolean,
)
