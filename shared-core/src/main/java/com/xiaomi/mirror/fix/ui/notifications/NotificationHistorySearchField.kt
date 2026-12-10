package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchBar
import top.yukonga.miuix.kmp.basic.SearchBarDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏常驻搜索框。
 *
 * 记录列表的主要操作就是查找某一条，所以搜索不像筛选那样藏在右上角菜单里，
 * 而是常驻在标题下方（与 KernelSU / HyperIsland / YumeBox 的日志、规则页一致）：
 * 收起时是一个胶囊形的「搜索」入口，点击后展开并自动聚焦、右侧出现「取消」。
 *
 * @param query 当前搜索词，与 [HistoryFilterState.query] 是同一份状态，列表即时过滤
 * @param expanded 是否处于展开（可输入）状态
 * @param onExpandedChange 展开状态变化；收起时 [InputField] 会自行清空搜索词并释放焦点
 */
@Composable
internal fun HistorySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    SearchBar(
        modifier = modifier.fillMaxWidth(),
        insideMargin = DpSize.Zero,
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        inputField = {
            InputField(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = { keyboard?.hide() },
                expanded = expanded,
                onExpandedChange = onExpandedChange,
                label = "搜索应用、包名、设备或内容",
                modifier = Modifier.fillMaxWidth()
            )
        },
        outsideEndAction = {
            Box(
                modifier = Modifier
                    .padding(start = 4.dp, end = 8.dp)
                    .sizeIn(
                        minWidth = 48.dp,
                        minHeight = SearchBarDefaults.InputFieldMinHeight
                    )
                    .clickable { onExpandedChange(false) },
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(text = "取消", color = MiuixTheme.colorScheme.primary)
            }
        }
    ) {}
}
