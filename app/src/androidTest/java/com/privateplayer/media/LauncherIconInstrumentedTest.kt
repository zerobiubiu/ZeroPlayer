package com.privateplayer.media

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 从目标包的编译资源读取日间、夜间自适应图标与 Android 13 单色层，不用设计稿替代系统 Drawable。 */
@RunWith(AndroidJUnit4::class)
class LauncherIconInstrumentedTest {
    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun installedAdaptiveIconsShareColorAndMonochromeArtwork() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(app.applicationInfo.icon in listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round))

        val lightContext = withNightMode(app, Configuration.UI_MODE_NIGHT_NO)
        val darkContext = withNightMode(app, Configuration.UI_MODE_NIGHT_YES)

        val lightMono = verifyMode(lightContext, expectDarkBackdrop = false, exportEvidence = true)
        val darkMono = verifyMode(darkContext, expectDarkBackdrop = true, exportEvidence = false)
        val lightNormal = render(lightContext.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable)
        val darkNormal = render(darkContext.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable)
        try {
            assertTrue("日间与夜间单色层应保持同一剪影", lightMono.sameAs(darkMono))
            assertFalse("夜间模式图标应与浅色主题明显区分", lightNormal.sameAs(darkNormal))
        } finally {
            lightMono.recycle(); darkMono.recycle(); lightNormal.recycle(); darkNormal.recycle()
        }
    }

    private fun verifyMode(
        context: Context,
        expectDarkBackdrop: Boolean,
        exportEvidence: Boolean,
    ): Bitmap {
        val normal = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val round = context.getDrawable(R.mipmap.ic_launcher_round) as AdaptiveIconDrawable
        val normalImage = render(normal)
        val roundImage = render(round)
        val bgImage = render(requireNotNull(normal.background))
        val mono = render(requireNotNull(normal.monochrome))
        val roundMono = render(requireNotNull(round.monochrome))
        try {
            assertTrue("同一系统遮罩下普通与圆形入口不一致", normalImage.sameAs(roundImage))
            assertTrue("圆形入口缺少相同单色图形", mono.sameAs(roundMono))
            val ink = IntArray(SIDE * SIDE)
            mono.getPixels(ink, 0, SIDE, 0, 0, SIDE, SIDE)
            var transparentBetweenStrokes = 0
            for (y in 0 until SIDE) {
                val first = (0 until SIDE).firstOrNull { x -> Color.alpha(ink[y * SIDE + x]) > 240 } ?: continue
                val last = (SIDE - 1 downTo first).first { x -> Color.alpha(ink[y * SIDE + x]) > 240 }
                transparentBetweenStrokes += (first..last).count { x -> Color.alpha(ink[y * SIDE + x]) < 16 }
            }
            assertTrue("单色图形应包含棱镜间隙与中心暗腔", transparentBetweenStrokes > 100)

            // 核对渐变背景层明度符合日间/夜间预期，且前景与背景存在可见像素差。
            val sampleBg = bgImage.getPixel(SIDE / 8, SIDE / 8)
            val luminance = (Color.red(sampleBg) * 299 + Color.green(sampleBg) * 587 + Color.blue(sampleBg) * 114) / 1000
            if (expectDarkBackdrop) {
                assertTrue("夜间背景应为深色，实际亮度=$luminance", luminance < 64)
            } else {
                assertTrue("浅色背景应为高明度浅瓷色，实际亮度=$luminance", luminance > 200)
            }

            val colors = IntArray(SIDE * SIDE)
            val bgColors = IntArray(SIDE * SIDE)
            normalImage.getPixels(colors, 0, SIDE, 0, 0, SIDE, SIDE)
            bgImage.getPixels(bgColors, 0, SIDE, 0, 0, SIDE, SIDE)
            val foregroundPixels = colors.indices.count { i ->
                Color.alpha(colors[i]) == 255 && colorDistance(colors[i], bgColors[i]) > 48
            }
            assertTrue("前景分光棱镜像素数不足：$foregroundPixels", foregroundPixels > 2000)

            if (exportEvidence && InstrumentationRegistry.getArguments().getString("launcherEvidence") == "true") {
                val glyph = requireNotNull(normal.monochrome).mutate().apply { setTint(context.getColor(android.R.color.system_accent1_900)) }
                val preview = render(glyph, context.getColor(android.R.color.system_accent1_100))
                try {
                    File(context.cacheDir, "launcher-monochrome.png").outputStream().use { check(preview.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { preview.recycle() }
            }
            android.util.Log.i(
                "ZeroPlayerIconProof",
                "mode=${if (expectDarkBackdrop) "night" else "light"} bgLuma=$luminance fgPixels=$foregroundPixels transparentBetweenStrokes=$transparentBetweenStrokes",
            )
            return mono.copy(Bitmap.Config.ARGB_8888, false)
        } finally {
            normalImage.recycle(); roundImage.recycle(); bgImage.recycle(); mono.recycle(); roundMono.recycle()
        }
    }

    private fun withNightMode(base: Context, nightFlags: Int): Context {
        val config = Configuration(base.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightFlags
        return base.createConfigurationContext(config)
    }

    private fun colorDistance(a: Int, b: Int): Int =
        kotlin.math.abs(Color.red(a) - Color.red(b)) +
            kotlin.math.abs(Color.green(a) - Color.green(b)) +
            kotlin.math.abs(Color.blue(a) - Color.blue(b))

    private fun render(drawable: Drawable, background: Int = Color.TRANSPARENT): Bitmap =
        Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888).apply {
            eraseColor(background)
            drawable.setBounds(0, 0, SIDE, SIDE)
            drawable.draw(Canvas(this))
        }

    private companion object { const val SIDE = 216 }
}
