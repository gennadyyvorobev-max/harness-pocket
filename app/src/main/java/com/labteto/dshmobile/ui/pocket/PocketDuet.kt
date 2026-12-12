package com.labteto.dshmobile.ui.pocket

import android.animation.ValueAnimator
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.labteto.dshmobile.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun PocketDuet(modifier: Modifier) {
    val context = LocalContext.current
    val enabled = ValueAnimator.areAnimatorsEnabled()
    val atlas by produceState<ImageBitmap?>(null, context, enabled) {
        if (enabled) value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.pocket_duet_atlas)?.asImageBitmap() }.getOrNull()
        }
    }
    val frame = produceState(0, atlas) {
        if (atlas != null) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { value = (((it - start) / 125_000_000L) % 24L).toInt() }
        }
    }
    val sheet = atlas
    if (sheet == null) {
        Image(painterResource(R.drawable.pocket_duet_still), contentDescription = null, modifier = modifier)
    } else {
        Canvas(modifier) { drawDuetCell(sheet, frame.value) }
    }
}

private fun DrawScope.drawDuetCell(atlas: ImageBitmap, frame: Int) {
    val w = atlas.width / 6
    val h = atlas.height / 4
    drawImage(atlas, srcOffset = IntOffset(frame % 6 * w, frame / 6 * h), srcSize = IntSize(w, h),
        dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)))
}
