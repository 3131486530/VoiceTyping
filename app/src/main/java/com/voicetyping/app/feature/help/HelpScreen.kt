package com.voicetyping.app.feature.help

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** 帮助页条目：标题、图标与若干要点 */
private data class HelpEntry(
    val icon: ImageVector,
    val title: String,
    val points: List<String>,
) {
    /** 标题或任一要命中关键词即视为命中 */
    fun matches(keyword: String): Boolean {
        if (keyword.isEmpty()) return true
        if (title.contains(keyword, ignoreCase = true)) return true
        return points.any { it.contains(keyword, ignoreCase = true) }
    }
}

/** 快速上手步骤 */
private data class HelpStep(val title: String, val description: String)

private const val ISSUES_URL = "https://github.com/3131486530/VoiceTyping/issues"

private val HELP_STEPS = listOf(
    HelpStep(
        title = "新建作品",
        description = "在书架页点「新建作品」，填好书名即可创建；已有文稿也可以用「导入 TXT 小说」直接带进来。",
    ),
    HelpStep(
        title = "写下第一章",
        description = "进入作品后在章节列表新建章节，点开正文就能开始写作，内容会自动保存。",
    ),
    HelpStep(
        title = "搭好设定与大纲",
        description = "大纲页维护人物、地点、势力等设定项；「白板与关系图」可以梳理人物关系与剧情走向。",
    ),
    HelpStep(
        title = "备份你的稿子",
        description = "在工具页配置「云同步」，把创作数据定期备份到你自己的 WebDAV 网盘，换设备也不会丢。",
    ),
)

private val HELP_GUIDES = listOf(
    HelpEntry(
        icon = Icons.Outlined.AutoStories,
        title = "作品与章节管理",
        points = listOf(
            "书架页集中展示全部作品，支持新建作品与导入 TXT 小说并按章节建立作品。",
            "作品可以建分组并随时筛选；长按作品卡片进入多选，可批量移动到分组或批量移入回收站。",
            "进入作品后可在章节列表新建、重命名章节，正文改动会自动保存。",
        ),
    ),
    HelpEntry(
        icon = Icons.Outlined.EditNote,
        title = "写作与编辑",
        points = listOf(
            "正文支持加粗、斜体、下划线、字号、字色与对齐等基础格式。",
            "「查找替换」用于定位并替换正文中的词句；「段落整理」按统一规则整理段落缩进与空行。",
            "「自动替换」按自定义规则在输入时替换词句，适合统一人名、修正习惯用词。",
            "快捷输入栏提供常用标点与符号，可开关成对符号自动补全。",
        ),
    ),
    HelpEntry(
        icon = Icons.Outlined.Tune,
        title = "排版与高亮设置",
        points = listOf(
            "「排版设置」可调字号、字色、行间距、字间距、左右边距与段首缩进，并控制自动空行与断行规则。",
            "标题的字号、颜色、对齐、顶边距可以单独设置，也可以一键恢复默认标题格式。",
            "「高亮设置」可开关对话高亮、管理自定义高亮分组与颜色。",
        ),
    ),
    HelpEntry(
        icon = Icons.Outlined.AccountTree,
        title = "大纲、白板与设定",
        points = listOf(
            "大纲页按分组维护人物、地点、势力等设定项，动笔前先把设定写清楚。",
            "「白板与关系图」用节点与连线展示人物关系、剧情脉络，适合梳理复杂结构。",
        ),
    ),
    HelpEntry(
        icon = Icons.Outlined.Casino,
        title = "取材工具",
        points = listOf(
            "「随机取名」按姓氏、名字、前缀等维度组合生成人名；词库可以在取名面板中自行维护。",
            "「敏感词检测」会扫描正文并标出命中的词条，发布前先自查一遍更稳妥。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.MenuBook,
        title = "阅读模式与朗读",
        points = listOf(
            "阅读模式把正文排成整页阅读版式，可调字号与显示效果，方便通读全章。",
            "阅读模式支持朗读，校对或跟读时不必一直盯着屏幕。",
        ),
    ),
    HelpEntry(
        icon = Icons.Outlined.BarChart,
        title = "码字统计",
        points = listOf(
            "统计页汇总每日与每部作品的码字量，可以回看自己的更新节奏。",
            "写作页工具栏也能随时查看当天进度，不必离开正文。",
        ),
    ),
    HelpEntry(
        icon = Icons.Outlined.Cloud,
        title = "云同步（WebDAV）",
        points = listOf(
            "在工具页「云同步」填写 WebDAV 地址、账号与密码，测试连接通过后即可同步。",
            "使用坚果云时，密码填「安全选项」中生成的应用密码，而不是登录密码。",
            "连接后会定期自动同步，应用启动时会补同步一次；需要单独同步时点「立即同步」。",
            "同步按章节增量上传，只传输改动过的章节；网络等原因失败会自动重试一次。",
            "本机与云端都改动同一文件时会保留「冲突副本」，可在对比中选择用副本替换当前文件。",
            "「同步历史」保留最近几次同步的结果，点条目可查看当次明细。",
        ),
    ),
    HelpEntry(
        icon = Icons.Outlined.DeleteOutline,
        title = "回收站",
        points = listOf(
            "删除的作品与章节会先进入回收站，在工具页进入回收站即可恢复。",
            "在回收站中再次清除后无法找回，删稿前建议先做一次备份。",
        ),
    ),
    HelpEntry(
        icon = Icons.Outlined.DashboardCustomize,
        title = "界面与常用入口",
        points = listOf(
            "书架页顶栏的「工具」入口打开工具页，云同步、回收站、码字统计、随机取名、设置与关于都集中在那里。",
            "写作页顶栏可打开大纲、白板、阅读模式、排版设置与各类编辑工具，正文区域尽量留给文字本身。",
            "书架上的更新提示可以直接跳到关于页查看新版本。",
        ),
    ),
)

private val HELP_FAQS = listOf(
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "我的稿子会被上传到服务器吗？",
        points = listOf(
            "不会。作品、章节、设定等创作数据默认保存在本机，不联网也能正常写作。",
            "只有在你主动配置并使用「云同步」后，数据才会上传到你指定的 WebDAV 网盘。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "换手机后怎么把作品带过去？",
        points = listOf(
            "先在旧设备完成一次云同步，再在新设备用同一个 WebDAV 账号连接并同步。",
            "也可以把导出的文本文件拷到新设备，用「导入 TXT 小说」重新建立作品。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "云同步一直连接失败怎么办？",
        points = listOf(
            "先确认服务器地址完整、以 https:// 开头，账号与密码没有多余空格。",
            "坚果云等网盘需在「安全选项」中生成应用密码，第三方客户端一般不能直接用登录密码。",
            "自建服务器若使用自签证书，需要开启「忽略证书错误」或「允许 HTTP 连接」后重试。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "同步后出现「冲突副本」是什么？",
        points = listOf(
            "表示同一文件在本机与云端都被改动过。应用会把其中一版另存为冲突副本，不会直接覆盖你的内容。",
            "在云同步页的冲突对比里查看两版内容，再决定用副本替换当前文件，或定位副本文件另行处理。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "误删的章节还能找回来吗？",
        points = listOf(
            "能。被删除的作品与章节会先进入「回收站」，在工具页进入回收站即可恢复。",
            "若已在回收站中彻底清除，则无法找回，重要稿件建议先做一次同步备份。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "写作时内容会自动保存吗？",
        points = listOf(
            "会自动保存。正文改动会写入本机，不需要手动点保存。",
            "担心丢失时，确认云同步处于「已连接」状态，并留意写作页顶部的保存状态提示。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "想反馈问题或建议怎么联系？",
        points = listOf(
            "点本页底部的「反馈建议」可以跳转到项目 Issue 页提交。",
            "附上复现步骤、系统版本与截图，会更方便定位问题。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "纸张模式在哪里打开？",
        points = listOf(
            "纸张模式会把正文按 A4 分页显示，需要足够的横向空间，手机屏幕放不下，因此端内不提供。",
            "正文按屏幕宽度连续排版，字号、边距等设置照常生效。",
        ),
    ),
    HelpEntry(
        icon = Icons.AutoMirrored.Outlined.HelpOutline,
        title = "不会用的功能去哪里查？",
        points = listOf(
            "在工具页点「帮助」即可进入本页，功能指南与常见问题按使用场景分组，可以按需查阅。",
            "顶部搜索框输入关键词（如「同步」「高亮」「取名」）会即时过滤条目并自动展开命中项。",
        ),
    ),
)

/** 帮助页：搜索框 + 快速上手 + 功能指南 + 常见问题 + 反馈入口 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val expandedTitles = remember { mutableStateMapOf<String, Boolean>() }
    val keyword = query.trim()
    val guides = remember(keyword) { HELP_GUIDES.filter { it.matches(keyword) } }
    val faqs = remember(keyword) { HELP_FAQS.filter { it.matches(keyword) } }
    val hasResult = guides.isNotEmpty() || faqs.isNotEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("帮助") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("搜索功能或问题，如「同步」「高亮」") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "清空搜索")
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.height(20.dp))
            if (keyword.isEmpty()) {
                SectionTitle("快速上手")
                HELP_STEPS.forEachIndexed { index, step ->
                    StepRow(index = index + 1, step = step)
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(10.dp))
            }
            if (guides.isNotEmpty()) {
                SectionTitle("功能指南")
                guides.forEach { entry ->
                    val expanded = keyword.isNotEmpty() || expandedTitles[entry.title] == true
                    EntryCard(
                        entry = entry,
                        expanded = expanded,
                        onToggle = { expandedTitles[entry.title] = !expanded },
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(10.dp))
            }
            if (faqs.isNotEmpty()) {
                SectionTitle("常见问题")
                faqs.forEach { entry ->
                    val expanded = keyword.isNotEmpty() || expandedTitles[entry.title] == true
                    EntryCard(
                        entry = entry,
                        expanded = expanded,
                        onToggle = { expandedTitles[entry.title] = !expanded },
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(10.dp))
            }
            if (!hasResult) {
                Text(
                    text = "没有找到与「$keyword」相关的内容，换个关键词试试。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            FeedbackCard(
                onFeedback = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ISSUES_URL))
                    try {
                        context.startActivity(intent)
                    } catch (exception: ActivityNotFoundException) {
                        // 设备上没有可打开该链接的应用，静默忽略
                        Log.w("HelpScreen", "打开反馈页失败", exception)
                    }
                },
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
    )
}

@Composable
private fun StepRow(index: Int, step: HelpStep) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = index.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = step.title, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                text = step.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EntryCard(entry: HelpEntry, expanded: Boolean, onToggle: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = entry.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(if (expanded) 180f else 0f),
                )
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    entry.points.forEach { point ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 7.dp)
                                    .size(5.dp)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = point,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedbackCard(onFeedback: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "没找到答案？", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "把遇到的问题和复现步骤写下来，我们会尽快跟进。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onFeedback) {
                Text("反馈建议")
            }
        }
    }
}