package com.example.carwithin.feature.projection.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.AppTextButton
import com.example.carwithin.core.designsystem.component.AppTopBar
import com.example.carwithin.core.designsystem.component.OutlineButton
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.ProgressRing
import com.example.carwithin.core.designsystem.component.RoundIconButton
import com.example.carwithin.core.designsystem.component.SmallOutlineButton
import com.example.carwithin.core.designsystem.component.SmallPrimaryButton
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.model.connection.HotspotCredentials
import com.example.carwithin.core.model.connection.InstrumentQrParser
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun ScanScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        actions.refreshEnvironment()
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    var torchOn by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var pendingCredentials by remember { mutableStateOf<HotspotCredentials?>(null) }
    var submitted by remember { mutableStateOf(false) }
    val connectingSsid = ui.hotspotConnectingSsid
    val qrError = ui.hotspotError?.takeIf { ui.hotspotErrorFromQr }
    val latestConnecting by rememberUpdatedState(connectingSsid)
    val latestSubmitted by rememberUpdatedState(submitted)
    val latestActions by rememberUpdatedState(actions)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AppTopBar(
            title = "扫码连接",
            subtitle = "扫描仪表盘上的 Wi-Fi 二维码",
            onBack = actions::back,
            trailing = {
                RoundIconButton(
                    icon = ImageVector.vectorResource(DesignR.drawable.ic_flashlight),
                    contentDescription = if (torchOn) "关闭手电筒" else "打开手电筒",
                    onClick = { torchOn = !torchOn },
                    active = torchOn,
                )
            },
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF050505)),
            ) {
                if (hasPermission) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            QrScannerView(ctx).apply {
                                onDecoded = { raw ->
                                    if (!latestSubmitted && latestConnecting == null) {
                                        val parsed = InstrumentQrParser.parse(raw)
                                        if (parsed == null) {
                                            scanError = "未识别到光阳仪表二维码，请对准仪表盘上的二维码"
                                        } else {
                                            scanError = null
                                            pendingCredentials = parsed
                                            submitted = true
                                            latestActions.connectScannedHotspot(parsed)
                                        }
                                    }
                                }
                                onError = { message -> scanError = message }
                            }
                        },
                        update = { view -> view.setTorch(torchOn) },
                        onRelease = { view -> view.release() },
                    )
                } else {
                    Column(
                        Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            ImageVector.vectorResource(DesignR.drawable.ic_qr),
                            contentDescription = null,
                            tint = OnSurfaceVariant,
                            modifier = Modifier.size(36.dp),
                        )
                        Text("需要相机权限才能扫码", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "相机仅用于识别仪表盘上的 Wi-Fi 二维码。",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant,
                        )
                        PrimaryButton(
                            text = "授予相机权限",
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        )
                        AppTextButton("打开应用权限设置", onClick = actions::openAppDetails)
                    }
                }
                ScannerOverlay(Modifier.fillMaxSize())
            }

            when {
                connectingSsid != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ProgressRing(size = 22.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("已识别仪表二维码", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "正在连接 $connectingSsid…",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnSurfaceVariant,
                            )
                        }
                    }
                }
                qrError != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(qrError, style = MaterialTheme.typography.bodySmall, color = Error)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SmallPrimaryButton(
                                text = "重试连接",
                                enabled = pendingCredentials != null,
                                onClick = { pendingCredentials?.let(actions::connectScannedHotspot) },
                            )
                            SmallOutlineButton(
                                text = "重新扫码",
                                onClick = {
                                    actions.resetHotspotState()
                                    pendingCredentials = null
                                    submitted = false
                                    scanError = null
                                },
                            )
                        }
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "将仪表盘上的 Wi-Fi 二维码放入框内",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "自动识别车机热点 SSID 与连接参数",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant,
                        )
                    }
                }
            }
            scanError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Error)
            }

            OutlineButton(
                text = "手动配置（扫描热点）",
                onClick = actions::openConnectionFromHome,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "也可以进入连接设置，扫描附近热点后选择仪表热点并使用默认密码连接。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ScannerOverlay(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "qr-scan")
    val progress by transition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.84f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scan-line",
    )
    Canvas(modifier) {
        val margin = 22.dp.toPx()
        val corner = 26.dp.toPx()
        val stroke = 3.dp.toPx()
        val color = Color(0xFFFF5252)
        val left = margin
        val top = margin
        val right = size.width - margin
        val bottom = size.height - margin
        fun bracket(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(color, Offset(x, y), Offset(x + dx, y), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(color, Offset(x, y), Offset(x, y + dy), strokeWidth = stroke, cap = StrokeCap.Round)
        }
        bracket(left, top, corner, corner)
        bracket(right, top, -corner, corner)
        bracket(left, bottom, corner, -corner)
        bracket(right, bottom, -corner, -corner)
        val lineY = top + (bottom - top) * progress
        val inset = 10.dp.toPx()
        drawLine(
            Primary.copy(alpha = 0.9f),
            Offset(left + inset, lineY),
            Offset(right - inset, lineY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}
