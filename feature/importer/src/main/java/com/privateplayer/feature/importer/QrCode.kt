package com.privateplayer.feature.importer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** 固定浅底深码点，不随系统暗色反转；仅生成位矩阵，不引入扫描相机模块。 */
@Composable
internal fun QrCodeCard(url: String, modifier: Modifier = Modifier) {
    val matrix = remember(url) {
        runCatching {
            QRCodeWriter().encode(
                url,
                BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(
                    EncodeHintType.MARGIN to 2,
                    EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                    EncodeHintType.CHARACTER_SET to "UTF-8",
                ),
            )
        }.getOrNull()
    }
    if (matrix == null) return
    val description = stringResource(R.string.wifi_qr_description)
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .size(168.dp)
            .semantics { contentDescription = description },
    ) {
        QrMatrix(matrix)
    }
}

@Composable
private fun QrMatrix(matrix: BitMatrix) {
    Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        val cell = minOf(size.width / matrix.width, size.height / matrix.height)
        val left = (size.width - cell * matrix.width) / 2f
        val top = (size.height - cell * matrix.height) / 2f
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    drawRect(
                        color = Color(0xFF131218),
                        topLeft = Offset(left + x * cell, top + y * cell),
                        size = Size(cell + 0.35f, cell + 0.35f),
                    )
                }
            }
        }
    }
}
