package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.*

import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.ui.settings.LocalizedText as Text
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.SubcomposeAsyncImage
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton as Button
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator as CircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeIconButton as IconButton
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.components.RuntimeSettingsScaffold
import top.wkbin.taixu.feature.settings.R
// 赞赏码与赞助邮箱
private const val SPONSOR_EMAIL = "wangkebin1997@gmail.com"
// 收款码已打包进 settings 模块 mipmap 资源（settings_qr_*），离线可用、不依赖外网
private val SPONSOR_ALIPAY_QR_RES = R.mipmap.settings_qr_alipay
private val SPONSOR_WECHAT_QR_RES = R.mipmap.settings_qr_wechat

/**
 * 二级子页 5：赞助支持（鸣谢名单来自 GitHub 上的 sponsors.json，进入页面时才拉取）
 */
@Composable
fun SponsorScreen(
    onBack: () -> Unit,
    viewModel: SponsorListViewModel? = previewOrNull { koinViewModel() },
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val sponsorState by viewModel?.state?.collectAsStateWithLifecycle() ?: previewStateOf(SponsorListUiState.Loading)
    var showAlipayQrDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showWeChatQrDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    if (showAlipayQrDialog) {
        SponsorQrDialog(
            title = "Alipay tip code",
            qrRes = SPONSOR_ALIPAY_QR_RES,
            onDismiss = { showAlipayQrDialog = false },
        )
    }
    if (showWeChatQrDialog) {
        SponsorQrDialog(
            title = "WeChat tip code",
            qrRes = SPONSOR_WECHAT_QR_RES,
            onDismiss = { showWeChatQrDialog = false },
        )
    }

    RuntimeSettingsScaffold(
        title = "Sponsor", onBack = onBack,
        actions = {
            IconButton(onClick = { viewModel?.refresh() }, contentDescription = "Refresh list") {
                RuntimeIcon(RuntimeIconName.Refresh, Modifier.size(20.dp))
            }
        },
    ) {
        // 顶部引言
        item {
            SettingsDetailCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
                contentPadding = PaddingValues(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RuntimeTheme.shapes.medium)
                                .background(RuntimeTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            RuntimeIcon(RuntimeIconName.Sponsor, Modifier.size(22.dp), tint = RuntimeTheme.colorScheme.onTertiaryContainer)
                        }
                        Text(
                            "Thanks for considering sponsoring TaiXu",
                            style = RuntimeTheme.typography.titleMedium,
                        )
                    }
                    Text(
                        "TaiXu is completely free and open source, maintained independently by the author in their spare time. Every sponsorship goes toward API tokens and ongoing development, helping us make the project better.",
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 赞助方式
        item {
            top.wkbin.taixu.ui.components.RuntimeSectionTitle("Ways to sponsor")
            PreferenceSegments {
                row { SettingsRow(RuntimeIconName.Sponsor, "Alipay tip code", "Scan with Alipay to tip any amount", onClick = { showAlipayQrDialog = true }) }
                row { SettingsRow(RuntimeIconName.Sponsor, "WeChat tip code", "Scan with WeChat to tip any amount", onClick = { showWeChatQrDialog = true }) }
                row { SettingsRow(RuntimeIconName.Mail, "Token sponsorship", "Email: wangkebin1997@gmail.com · just send an email", onClick = { sendSponsorEmail(context) }) }
            }
        }

        // 回馈与鸣谢
        item {
            top.wkbin.taixu.ui.components.RuntimeSectionTitle("Thanks & credits")
            PreferenceSurface {
                when (val s = sponsorState) {
                    SponsorListUiState.Loading -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(10.dp))
                            Text(
                                "Loading credits list…",
                                style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is SponsorListUiState.Error -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "List failed to load: ${s.message}",
                                style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { viewModel?.refresh() }) {
                                Text("Retry")
                            }
                        }
                    }
                    is SponsorListUiState.Success -> {
                        SponsorKindGroup("Financial sponsors", s.entries.filter { it.kind == SponsorKind.Funding })
                        SponsorKindGroup("Resource sponsors", s.entries.filter { it.kind == SponsorKind.Resource })
                        SponsorKindGroup("Contributors", s.entries.filter { it.kind == SponsorKind.Contribution })
                    }
                }
            }
        }
    }
}

/** 将打包在 mipmap 中的赞赏码二维码保存至系统相册 Pictures/TaiXu */
private fun saveSponsorQrToGallery(context: Context, qrRes: Int, namePrefix: String): Boolean {
    val resolver = context.contentResolver
    val filename = "taixu-sponsor-$namePrefix-${System.currentTimeMillis()}.png"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, filename)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TaiXu")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val target = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return runCatching {
        val bitmap = BitmapFactory.decodeResource(context.resources, qrRes)
            ?: error("Cannot decode tip code resource")
        resolver.openOutputStream(target)?.use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        } ?: error("Cannot write target file")
        resolver.update(
            target,
            ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
            null,
            null,
        )
        true
    }.getOrElse {
        resolver.delete(target, null, null)
        false
    }
}

/** 赞赏码弹窗：展示打包在 mipmap 中的二维码图片 */
@Composable
private fun SponsorQrDialog(
    title: String,
    qrRes: Int,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RuntimeIcon(RuntimeIconName.Sponsor, Modifier.size(22.dp), tint = RuntimeTheme.colorScheme.onSurface)
                Text(title, fontWeight = FontWeight.Medium)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 220.dp).fillMaxWidth().aspectRatio(1f)
                        .clip(RuntimeTheme.shapes.large)
                        .background(RuntimeTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    SubcomposeAsyncImage(
                        model = qrRes,
                        contentDescription = "$title image",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        error = {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                RuntimeIcon(RuntimeIconName.Sponsor, Modifier.size(32.dp), tint = RuntimeTheme.colorScheme.onSurface)
                                Text(
                                    "QR code failed to load. Please try again later",
                                    style = RuntimeTheme.typography.bodySmall,
                                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                }
                Text(
                    "Open the corresponding app and scan to tip. Thanks for your support",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val prefix = if (title.contains("WeChat")) "wechat" else "alipay"
                    val success = saveSponsorQrToGallery(context, qrRes, prefix)
                    if (success) {
                        Toast.makeText(context, "QR code saved to gallery", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Save failed. Please try again later", Toast.LENGTH_SHORT).show()
                    }
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RuntimeIcon(RuntimeIconName.Download, Modifier.size(16.dp), tint = RuntimeTheme.colorScheme.onPrimary)
                    Text("Save to gallery", color = RuntimeTheme.colorScheme.onPrimary, maxLines = 1)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

/** 唤起邮件客户端撰写 Token 赞助邮件（正文预填模板）；无邮件客户端时复制邮箱兜底 */
private fun sendSponsorEmail(context: Context) {
    val body = buildString {
        appendLine("Hi, I would like to sponsor TaiXu with a token to support your continued development:")
        appendLine()
        appendLine("API Base URL: ")
        appendLine("API Key: ")
        appendLine("Model name (optional): ")
        appendLine()
        appendLine("Thank you for your work!")
    }
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SPONSOR_EMAIL")).apply {
        putExtra(Intent.EXTRA_SUBJECT, "TaiXu Token sponsorship")
        putExtra(Intent.EXTRA_TEXT, body)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("TaiXu sponsorship email", SPONSOR_EMAIL))
        Toast.makeText(context, "Sponsorship email copied: $SPONSOR_EMAIL. Open your mail app to write", Toast.LENGTH_LONG).show()
    }
}

/** 鸣谢分类块：标题 + 头像名单（FlowRow 胶囊），空列表时显示占位文案 */
@Composable
private fun SponsorKindGroup(
    title: String,
    entries: List<SponsorEntry>,
) {
    Column(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = RuntimeTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
        if (entries.isEmpty()) {
            Text(
                text = "None yet. Thanks to everyone who quietly supports us",
                style = RuntimeTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = RuntimeTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                entries.forEach { entry -> SponsorChip(entry) }
            }
        }
    }
}

/** 单个鸣谢胶囊：头像 + 名称（可选补充说明） */
@Composable
private fun SponsorChip(entry: SponsorEntry) {
    Surface(
        shape = CircleShape,
        color = RuntimeTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(RuntimeTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                RuntimeIcon(
                    RuntimeIconName.Sponsor,
                    Modifier.size(14.dp),
                    tint = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                if (entry.avatarUrl.isNotBlank()) {
                    SubcomposeAsyncImage(
                        model = entry.avatarUrl,
                        contentDescription = entry.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Text(
                    entry.name,
                    style = RuntimeTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = RuntimeTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.note != null) {
                    Text(
                        entry.note,
                        style = RuntimeTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
