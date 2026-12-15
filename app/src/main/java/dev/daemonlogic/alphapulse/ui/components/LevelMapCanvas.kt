package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.daemonlogic.alphapulse.core.Formatters
import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.LevelMap
import dev.daemonlogic.alphapulse.data.model.LevelSource
import dev.daemonlogic.alphapulse.data.model.LevelZone
import dev.daemonlogic.alphapulse.data.model.ZoneType
import dev.daemonlogic.alphapulse.ui.theme.AmberWarning
import dev.daemonlogic.alphapulse.ui.theme.CardBackground
import dev.daemonlogic.alphapulse.ui.theme.CardBorder
import dev.daemonlogic.alphapulse.ui.theme.CrimsonBear
import dev.daemonlogic.alphapulse.ui.theme.CyanAccent
import dev.daemonlogic.alphapulse.ui.theme.EmeraldBull
import dev.daemonlogic.alphapulse.ui.theme.SlateTextMuted
import dev.daemonlogic.alphapulse.ui.theme.SlateTextPrimary
import dev.daemonlogic.alphapulse.ui.theme.SlateTextSecondary
import dev.daemonlogic.alphapulse.ui.theme.VioletAccent
import java.util.Locale

private fun zoneColor(type: ZoneType): Color = when (type) {
    ZoneType.HTF_RESISTANCE -> CrimsonBear
    ZoneType.HTF_SUPPORT -> EmeraldBull
    ZoneType.RECLAIM_ZONE -> VioletAccent
    ZoneType.LTF_PIVOT -> CyanAccent
    ZoneType.BREAKDOWN_ZONE -> Color(0xFFFF8A80)
    ZoneType.STOP_POOL -> Color(0xFFFFD54F)
}

/**
 * §8 structure map.
 *
 * C-86: the canvas now prints the price axis it draws against, so a band can be read as a
 * price rather than a colour. C-87: a tap resolves to a shelf and prints its detail instead
 * of promising interaction the chart did not have.
 */
@Composable
fun LevelMapCanvas(
    levelMap: LevelMap?,
    currentPrice: Double,
    activeCampaign: Campaign?,
    modifier: Modifier = Modifier
) {
    if (levelMap == null) return

    val minPrice = LevelMapAxis.minPrice(levelMap, currentPrice)
    val maxPrice = LevelMapAxis.maxPrice(levelMap, currentPrice)
    val ticks = LevelMapAxis.ticks(minPrice, maxPrice, count = 3)
    var selectedZone by remember(levelMap) { mutableStateOf<LevelZone?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CardBackground, RoundedCornerShape(10.dp))
            .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "INTERACTIVE LEVEL MAP (HTF + LTF)",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = CyanAccent,
                    letterSpacing = 0.5.sp
                )
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Last: ${Formatters.formatPrice5Dec(currentPrice)}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = SlateTextPrimary
                )
            )
        }

        // C-79: name the coin and the provenance, and print each shelf's price, so an
        // ATR-synthesised frame cannot be mistaken for observed structure.
        Text(
            text = "${levelMap.asset} · " + when (levelMap.provenance) {
                LevelSource.OBSERVED -> "OBSERVED SWING STRUCTURE"
                LevelSource.ATR_SYNTHESISED -> "SYNTHESISED FROM ATR \u2014 no candle history"
            },
            color = if (levelMap.provenance == LevelSource.ATR_SYNTHESISED) AmberWarning else SlateTextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 4.dp)
        )
        levelMap.zones.sortedByDescending { it.center }.take(4).forEach { zone ->
            Text(
                text = "${zone.timeframe} ${zone.zoneType.displayName}  " +
                    "${Formatters.formatPrice5Dec(zone.priceLow)} \u2013 " +
                    Formatters.formatPrice5Dec(zone.priceHigh),
                color = SlateTextSecondary,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(Color(0xFF090E1D), RoundedCornerShape(6.dp))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(6.dp))
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val canvasWidth = size.width
                val canvasHeight = size.height
                val span = maxOf(0.01, maxPrice - minPrice)

                fun priceToY(price: Double): Float {
                    val normalized = (maxPrice - price) / span
                    return (normalized * canvasHeight).toFloat().coerceIn(4f, canvasHeight - 4f)
                }

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                for (tick in ticks) {
                    val y = tick.fromTopFraction * canvasHeight
                    drawLine(
                        color = Color(0xFF1A263D),
                        start = Offset(0f, y),
                        end = Offset(canvasWidth, y),
                        pathEffect = dashEffect,
                        strokeWidth = 1f
                    )
                }

                levelMap.zones.forEach { zone ->
                    val yTop = priceToY(zone.priceHigh)
                    val yBottom = priceToY(zone.priceLow)
                    val zoneHeight = maxOf(4f, yBottom - yTop)
                    val color = zoneColor(zone.zoneType)
                    val isSelected = selectedZone?.id == zone.id

                    drawRect(
                        color = color.copy(alpha = if (isSelected) 0.42f else 0.18f),
                        topLeft = Offset(0f, yTop),
                        size = androidx.compose.ui.geometry.Size(canvasWidth, zoneHeight)
                    )
                    drawLine(
                        color = color,
                        start = Offset(0f, yTop),
                        end = Offset(canvasWidth, yTop),
                        strokeWidth = if (isSelected) 3f else 1.5f
                    )
                }

                if (currentPrice > 0.0) {
                    val y = priceToY(currentPrice)
                    drawLine(
                        color = Color.White,
                        start = Offset(0f, y),
                        end = Offset(canvasWidth, y),
                        strokeWidth = 1.5f
                    )
                }
            }

            // C-86: the price axis. Three printed ticks, top to bottom, with the last price
            // already printed in the header.
            Column(
                modifier = Modifier
                    .matchParentSize()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                ticks.forEach { tick ->
                    Text(
                        text = Formatters.formatPrice5Dec(tick.price),
                        color = SlateTextMuted,
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .background(Color(0xB3090E1D), RoundedCornerShape(2.dp))
                            .padding(horizontal = 2.dp)
                    )
                }
            }

            // C-87: the tap layer resolves a vertical fraction to the nearest shelf.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .testTag("level_map_tap")
                    .pointerInput(levelMap) {
                        detectTapGestures { offset ->
                            val fraction = if (size.height == 0) 0.5f
                            else offset.y / size.height.toFloat()
                            selectedZone = LevelMapAxis.nearestZone(
                                zones = levelMap.zones,
                                tapFraction = fraction,
                                minPrice = minPrice,
                                maxPrice = maxPrice
                            )
                        }
                    }
            )
        }

        Text(
            text = LevelMapDetail.text(selectedZone, currentPrice),
            color = if (selectedZone == null) SlateTextMuted else SlateTextPrimary,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .padding(top = 6.dp)
                .testTag("level_map_detail")
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendDot(CrimsonBear, "Supply/Resist")
            LegendDot(EmeraldBull, "Support Shelf")
            LegendDot(VioletAccent, "Reclaim Zone")
            LegendDot(Color(0xFFFFD54F), "Resting Ladder")
        }
    }
}

/** C-87: the sentence a tapped shelf prints. */
object LevelMapDetail {

    fun text(zone: LevelZone?, lastPrice: Double): String {
        if (zone == null) return "TAP A BAND FOR DETAIL"
        val distance = LevelMapAxis.distancePct(zone.center, lastPrice)
        return String.format(
            Locale.US,
            "%s %s  %s \u2013 %s  %+.2f%% from last  touches %d/%d  %s",
            zone.timeframe,
            zone.zoneType.displayName,
            Formatters.formatPrice5Dec(zone.priceLow),
            Formatters.formatPrice5Dec(zone.priceHigh),
            distance,
            zone.touches,
            LevelZone.TOUCH_CEILING,
            if (zone.source == LevelSource.ATR_SYNTHESISED) "ATR SYNTHESISED" else "OBSERVED"
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .background(color, RoundedCornerShape(1.dp))
        )
        Text(text = label, color = SlateTextMuted, fontSize = 7.sp)
    }
}
