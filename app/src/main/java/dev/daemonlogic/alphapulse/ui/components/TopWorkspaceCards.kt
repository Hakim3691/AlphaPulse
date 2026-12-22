package dev.daemonlogic.alphapulse.ui.components

/**
 * The headline cards at the top of the workspace.
 *
 * They summarise the screened universe, the active regime and the current
 * confidence, using the same numbers the engine consumed.
 *
 * Spec Ref: §40 Primary Dashboard
 */

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.daemonlogic.alphapulse.data.model.ModelArtifacts
import dev.daemonlogic.alphapulse.data.model.ModelDownloadState
import dev.daemonlogic.alphapulse.data.model.ModelLoadStatus
import dev.daemonlogic.alphapulse.domain.adaptive.NewsCatalystEngine
import dev.daemonlogic.alphapulse.domain.decision.DecisionReport
import dev.daemonlogic.alphapulse.domain.presentation.NeutralAttribution
import dev.daemonlogic.alphapulse.domain.presentation.StrategyConflicts
import dev.daemonlogic.alphapulse.domain.strategy.SignalDirection
import dev.daemonlogic.alphapulse.domain.strategy.StrategySignal
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import dev.daemonlogic.alphapulse.domain.ensemble.EnsembleWeighting
import dev.daemonlogic.alphapulse.domain.screener.UniverseCatalog
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import dev.daemonlogic.alphapulse.ui.theme.*
import dev.daemonlogic.alphapulse.core.Formatters
import java.util.Locale

@Composable
fun TopWorkspaceCards(
    screenedCoins: List<ScreenedCoin>,
    selectedSymbol: String,
    allActiveCoins: List<ScreenedCoin> = emptyList(),
    under10Only: Boolean,
    onSelectCoin: (String) -> Unit,
    onToggleUnder10: (Boolean) -> Unit,
    spotPrice: Double,
    spotChange: Double,
    high24h: Double,
    low24h: Double,
    modelState: ModelState,
    totalSettled: Int,
    coneHitRate: Double?,
    mountedModelIds: List<String> = emptyList(),
    decision: DecisionReport? = null,
    strategySignals: List<StrategySignal> = emptyList(),
    painPathPrior: String? = null,
    showAllActive: Boolean = false,
    onToggleShowAll: (Boolean) -> Unit = {},
    trainingStatus: String = "Idle",
    onRunBackgroundTraining: () -> Unit = {},
    onExportUniverseClick: () -> Unit = {},
    // Directive §3 / C-57: the two TSFM quick actions live on the weights card now.
    modelStates: Map<String, ModelDownloadState> = emptyMap(),
    newsHeadlines: List<String> = emptyList(),
    onDownloadModel: (String) -> Unit = {}
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: Screened Universe Selector & Spot Price. Stack on narrow viewports so
        // neither card is squeezed into clipped or wrapped readouts.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 400.dp
            if (narrow) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScreenedUniverseCard(
                        modifier = Modifier.fillMaxWidth(),
                        screenedCoins = screenedCoins,
                        allActiveCoins = allActiveCoins,
                        selectedSymbol = selectedSymbol,
                        under10Only = under10Only,
                        liveSpotPrice = spotPrice,
                        showAllActive = showAllActive,
                        onSelectCoin = onSelectCoin,
                        onToggleUnder10 = onToggleUnder10,
                        onToggleShowAll = onToggleShowAll,
                        onExportUniverseClick = onExportUniverseClick
                    )
                    SpotPriceCard(
                        modifier = Modifier.fillMaxWidth(),
                        spotPrice = spotPrice,
                        spotChange = spotChange,
                        high24h = high24h,
                        low24h = low24h,
                        painPathPrior = painPathPrior
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ScreenedUniverseCard(
                        modifier = Modifier.weight(1.3f),
                        screenedCoins = screenedCoins,
                        allActiveCoins = allActiveCoins,
                        selectedSymbol = selectedSymbol,
                        under10Only = under10Only,
                        liveSpotPrice = spotPrice,
                        showAllActive = showAllActive,
                        onSelectCoin = onSelectCoin,
                        onToggleUnder10 = onToggleUnder10,
                        onToggleShowAll = onToggleShowAll,
                        onExportUniverseClick = onExportUniverseClick
                    )
                    SpotPriceCard(
                        modifier = Modifier.weight(1f),
                        spotPrice = spotPrice,
                        spotChange = spotChange,
                        high24h = high24h,
                        low24h = low24h,
                        painPathPrior = painPathPrior
                    )
                }
            }
        }

        // Row 2: ML Ensemble Weights (Always Visible)
        val liquidityStatus = decision?.executionMode?.takeIf { it.isNotBlank() } ?: "Not Verified"
        MlEnsembleWeightsCard(
            modelState = modelState,
            totalSettled = totalSettled,
            coneHitRate = coneHitRate,
            mountedModelIds = mountedModelIds,
            modelStates = modelStates,
            newsHeadlines = newsHeadlines,
            onDownloadModel = onDownloadModel,
            regimeStatus = if (decision?.regimeFitted == true) "Ready" else "Not Fitted",
            liquidityStatus = liquidityStatus,
            trainingStatus = trainingStatus,
            onRunBackgroundTraining = onRunBackgroundTraining
        )

        // Row 3: the verdict those weights actually produced, with its reason.
        // D2: when the verdict is flat, the card also explains which gate failed.
        DecisionCard(
            decision = decision,
            attribution = NeutralAttribution.of(
                decision = decision,
                longCount = strategySignals.count { it.direction == SignalDirection.BULLISH },
                shortCount = strategySignals.count { it.direction == SignalDirection.BEARISH }
            ),
            explanation = NeutralAttribution.explain(
                decision = decision,
                longCount = strategySignals.count { it.direction == SignalDirection.BULLISH },
                shortCount = strategySignals.count { it.direction == SignalDirection.BEARISH }
            )
        )
    }
}

@Composable
fun ScreenedUniverseCard(
    modifier: Modifier = Modifier,
    screenedCoins: List<ScreenedCoin>,
    /** Full active universe for SHOW ALL; defaults to the screened rows when omitted. */
    allActiveCoins: List<ScreenedCoin> = emptyList(),
    selectedSymbol: String,
    under10Only: Boolean,
    /** C-99: used when the selected row has no usable price of its own. */
    liveSpotPrice: Double = 0.0,
    /** v1.1.3: false applies the quant screen; true shows every active pair. */
    showAllActive: Boolean = false,
    onSelectCoin: (String) -> Unit,
    onToggleUnder10: (Boolean) -> Unit,
    onToggleShowAll: (Boolean) -> Unit = {},
    onExportUniverseClick: () -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var highlight by remember { mutableStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    // The cap and the quant switch only narrow the chooser; the selected coin is always
    // offered so neither filter can make the coin the operator is inspecting inaccessible.
    val visibleCoins = UniverseSelectionLabel.visible(
        screens = screenedCoins,
        selectedSymbol = selectedSymbol,
        under10Only = under10Only,
        showAllActive = showAllActive,
        activeCoins = allActiveCoins
    )
    val matches = remember(visibleCoins, query) {
        UniverseSelectionLabel.matches(visibleCoins, query)
    }

    fun choose(symbol: String) {
        onSelectCoin(symbol)
        expanded = false
        query = ""
        highlight = 0
    }

    LaunchedEffect(expanded) {
        if (expanded) runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BrandSurface)
            .border(1.dp, BrandBorder, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = UniverseSelectionLabel.title(showAllActive),
                    color = TextTertiary,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().testTag("universe_card_title")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // SHOW ALL toggle: reveal every active pair and bypass the quant screen.
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (showAllActive) BrandAccent.copy(alpha = 0.2f) else BrandCard)
                            .border(
                                1.dp,
                                if (showAllActive) BrandAccent.copy(alpha = 0.4f) else BrandBorder,
                                RoundedCornerShape(4.dp)
                            )
                            .clickable { onToggleShowAll(!showAllActive) }
                            .testTag("universe_show_all")
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (showAllActive) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Active",
                                tint = BrandAccent,
                                modifier = Modifier.size(9.dp)
                            )
                        }
                        Text(
                            text = "SHOW ALL",
                            color = if (showAllActive) BrandAccent else TextSecondary,
                            fontSize = 7.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // <= $10 toggle chip
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (under10Only) BrandAccent.copy(alpha = 0.2f) else BrandCard)
                            .border(1.dp, if (under10Only) BrandAccent.copy(alpha = 0.4f) else BrandBorder, RoundedCornerShape(4.dp))
                            .clickable { onToggleUnder10(!under10Only) }
                            .testTag("universe_under10")
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (under10Only) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Active",
                                tint = BrandAccent,
                                modifier = Modifier.size(9.dp)
                            )
                        }
                        Text(
                            text = "≤ $10 Only",
                            color = if (under10Only) BrandAccent else TextSecondary,
                            fontSize = 7.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Directive §1: the universe export lives in this header now, not
                    // in the price prediction ledger. It exports the filtered list.
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(BrandCard)
                            .border(1.dp, BrandBorder, RoundedCornerShape(4.dp))
                            .clickable { onExportUniverseClick() }
                            .testTag("universe_export")
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "ACTIVE UNIVERSE",
                            tint = BrandBullish,
                            modifier = Modifier.size(9.dp)
                        )
                        Text(
                            text = "ACTIVE UNIVERSE",
                            color = BrandBullish,
                            fontSize = 7.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Dropdown trigger button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(BrandCard)
                    .border(1.dp, BrandBorder, RoundedCornerShape(6.dp))
                    .clickable {
                        expanded = true
                        query = ""
                        highlight = 0
                    }
                    .testTag("universe_selector_trigger")
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val displayLabel = UniverseSelectionLabel.of(
                        selectedSymbol = selectedSymbol,
                        coins = screenedCoins + allActiveCoins,
                        liveSpotPrice = liveSpotPrice
                    )

                    Text(
                        text = displayLabel,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "Open Dropdown",
                        tint = TextTertiary
                    )
                }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = {
                        expanded = false
                        query = ""
                    },
                    modifier = Modifier
                        .background(BrandSurface)
                        .border(1.dp, BrandBorder)
                ) {
                    // Searchable combobox: type-to-filter with keyboard navigation
                    // (Up / Down / Enter / Escape).
                    OutlinedTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            highlight = 0
                        },
                        placeholder = {
                            Text("Search coin…", color = TextTertiary, fontSize = 11.sp)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { matches.getOrNull(highlight)?.let { choose(it.symbol) } }
                        ),
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .widthIn(min = 240.dp)
                            .focusRequester(focusRequester)
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionDown -> {
                                        if (matches.isNotEmpty()) {
                                            highlight = (highlight + 1).coerceAtMost(matches.lastIndex)
                                        }
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        if (matches.isNotEmpty()) highlight = (highlight - 1).coerceAtLeast(0)
                                        true
                                    }
                                    Key.Enter, Key.NumPadEnter -> {
                                        matches.getOrNull(highlight)?.let { choose(it.symbol) }
                                        true
                                    }
                                    Key.Escape -> {
                                        expanded = false
                                        query = ""
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .testTag("universe_search_input")
                    )

                    if (matches.isEmpty()) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "No matching coin",
                                    color = TextTertiary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            },
                            onClick = {}
                        )
                    }

                    matches.forEachIndexed { idx, coin ->
                        DropdownMenuItem(
                            modifier = Modifier
                                .background(if (idx == highlight) BrandCard else Color.Transparent)
                                .testTag("universe_option_${coin.symbol}"),
                            text = {
                                Text(
                                    text = "${idx + 1}. ${coin.symbol.replace("USDT", "")} (${formatPrice(coin.lastPrice)})",
                                    color = if (coin.symbol == selectedSymbol) BrandAccent else TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                            },
                            onClick = { choose(coin.symbol) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = UniverseSelectionLabel.footer(showAllActive),
                    color = TextTertiary,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("universe_card_footer")
                )
                Text(
                    text = UniverseSelectionLabel.badge(visibleCoins.size),
                    color = BrandAccent,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("universe_card_badge")
                )
            }
        }
    }
}

@Composable
fun SpotPriceCard(
    modifier: Modifier = Modifier,
    spotPrice: Double,
    spotChange: Double,
    high24h: Double,
    low24h: Double,
    painPathPrior: String? = null
) {
    val isBull = spotChange >= 0
    val changeColor = if (isBull) BrandBullish else BrandBearish
    val changeBg = if (isBull) GreenGlow else RedGlow

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BrandSurface)
            .border(1.dp, BrandBorder, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "SPOT PRICE",
                color = TextTertiary,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = formatPrice(spotPrice),
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(changeBg)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${if (isBull) "+" else ""}${String.format(Locale.US, "%.2f", spotChange)}%",
                        color = changeColor,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("High", color = TextTertiary, fontSize = 9.sp)
                    Text(
                        formatPrice(high24h),
                        color = TextSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Low", color = TextTertiary, fontSize = 9.sp)
                    Text(
                        formatPrice(low24h),
                        color = TextSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // §3: the primary liquidity magnet, directly under the spot print.
            painPathPrior?.let { prior ->
                Text(
                    text = prior,
                    color = BrandNeural,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 11.sp
                )
            }
        }
    }
}

@Composable
fun MlEnsembleWeightsCard(
    modelState: ModelState,
    totalSettled: Int,
    coneHitRate: Double?,
    mountedModelIds: List<String> = emptyList(),
    modelStates: Map<String, ModelDownloadState> = emptyMap(),
    newsHeadlines: List<String> = emptyList(),
    liquidityStatus: String = "Not Verified",
    onDownloadModel: (String) -> Unit = {},
    regimeStatus: String = "Not Fitted",
    trainingStatus: String = "Idle",
    onRunBackgroundTraining: () -> Unit = {}
) {
    val weightedMembers = EnsembleWeighting.weightVector(modelState, mountedModelIds)
    val totalWeight = weightedMembers.sumOf { it.weight }
    val modelCount = weightedMembers.size
    // 3-4 members flex to the card width; 5 members keep their width and scroll.
    val scrollable = modelCount > 4
    val memberColors = listOf(BrandAmber, BrandNeural, BrandAccent, Color(0xFF22D3EE), BrandBullish, Color(0xFFA78BFA))

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(BrandSurface)
            .border(1.dp, BrandBorder, RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "ML ENSEMBLE WEIGHTS",
                    color = TextTertiary,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.fillMaxWidth()
                )

                // Let the action row scroll instead of squeezing the mode badge into a
                // one-character-wide column on narrow screens.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // The Chronos-3 / TimesFM quick actions sit on the weights they
                    // produce, not in the header (C-57).
                    HeaderModelActions(
                        modelStates = modelStates,
                        onDownloadModel = onDownloadModel
                    )
                    // v1.1.3: midnight background training status; tap to run the same
                    // shadow-train + hot-swap pass immediately.
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(BrandCard)
                            .border(1.dp, BrandBorder, RoundedCornerShape(4.dp))
                            .clickable { onRunBackgroundTraining() }
                            .testTag("training_status_badge")
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = trainingStatus,
                            color = if (trainingStatus.startsWith("Models Updated")) BrandBullish
                            else if (trainingStatus.startsWith("Training")) BrandAmber
                            else TextSecondary,
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(BrandCard)
                            .border(1.dp, BrandBorder, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = modelState.mode,
                            color = if (modelState.mode.contains("SGD")) BrandAccent else TextSecondary,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                weightedMembers.forEachIndexed { index, member ->
                    EnsembleWeightChip(
                        modifier = if (scrollable) Modifier.width(66.dp) else Modifier.weight(1f),
                        weightSymbol = member.member.weightSymbol,
                        modelLabel = member.member.modelLabel,
                        weight = member.weight,
                        accent = memberColors[index % memberColors.size]
                    )
                }
            }

            // v1.1.0: auxiliary engines beside the five weighted members. The News
            // Catalyst pill doubles as the DeBERTa download status (Ready / Not Downloaded).
            val newsState = modelStates[ModelArtifacts.NEWS_CATALYST.modelId]
            val newsReady = newsState?.status == ModelLoadStatus.READY
            val newsDownloading = newsState?.status == ModelLoadStatus.DOWNLOADING
            // The Liquidity pill must never claim Ready from a hardcoded stub: it follows
            // the execution mode the evaluation actually routed (or stays unverified).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AdaptiveEnginePill(
                    modifier = Modifier.weight(1f),
                    label = EnsembleWeighting.MARKET_REGIME_ENGINE,
                    status = regimeStatus,
                    accent = if (regimeStatus == "Ready") BrandNeural else BrandAmber,
                    tag = "engine_pill_regime"
                )
                AdaptiveEnginePill(
                    modifier = Modifier.weight(1f),
                    label = EnsembleWeighting.NEWS_CATALYST_ENGINE,
                    status = NewsCatalystEngine.statusOf(newsReady, newsHeadlines),
                    accent = if (newsReady) BrandBullish else BrandAmber,
                    tag = "engine_pill_news_catalyst",
                    onClick = if (newsReady || newsDownloading) null else ({
                        onDownloadModel(ModelArtifacts.NEWS_CATALYST.modelId)
                    })
                )
                AdaptiveEnginePill(
                    modifier = Modifier.weight(1f),
                    label = EnsembleWeighting.LIQUIDITY_EXECUTION_ENGINE,
                    status = liquidityStatus,
                    accent = if (liquidityStatus == "Not Verified") BrandAmber else BrandAccent,
                    tag = "engine_pill_liquidity_execution"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MODELS $modelCount · \u03a3W " +
                        String.format(Locale.US, "%.1f%%", totalWeight * 100.0),
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "VALID $totalSettled",
                        color = TextTertiary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "CONE " + (
                            if (coneHitRate != null) String.format(Locale.US, "%.1f%%", coneHitRate) else "--"
                        ),
                        color = BrandBullish,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun EnsembleWeightChip(
    modifier: Modifier,
    weightSymbol: String,
    modelLabel: String,
    weight: Double,
    accent: Color
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(BrandCard)
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp, vertical = 4.dp)
            .semantics { contentDescription = "$weightSymbol $modelLabel" },
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = weightSymbol,
            color = accent,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        Text(
                                text = modelLabel,
                    color = TextTertiary,
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
        )
        Text(
            text = String.format(Locale.US, "%.3f", weight),
            color = TextPrimary,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun AdaptiveEnginePill(
    modifier: Modifier,
    label: String,
    status: String,
    accent: Color,
    tag: String,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(BrandCard)
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(5.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .testTag(tag)
            .padding(horizontal = 5.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 7.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = status,
            color = accent,
            fontSize = 7.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun formatPrice(value: Double): String = Formatters.formatPrice5Dec(value)

/**
 * C-99/C-62 — what the universe selector says, and which rows it offers.
 *
 * The trigger used to print `$0.00000` whenever the selected coin's cached row had no
 * price (a row admitted by persistence, a stale cache, or a coin the price cap hid) — a
 * real-looking number the app had invented. It now falls back to the live spot and, when
 * neither is known, prints the symbol alone. The chooser narrows under the cap but always
 * keeps the selected coin, so the filter cannot make the inspected coin unreachable.
 */
object UniverseSelectionLabel {

    const val SCANNING = "Scanning Universe..."
    const val SELECT = "Select Coin..."
    const val SCREENED_TITLE = "SCREENED UNIVERSE"
    const val ALL_ACTIVE_TITLE = "ALL ACTIVE"
    const val SCREENED_FOOTER = "Calmar > 0 & Sharpe > 0"
    const val ALL_ACTIVE_FOOTER = "Active Pairs Only (Quant Bypassed)"

    /** Dynamic card header: the quant screen off reads ALL ACTIVE. */
    fun title(showAllActive: Boolean): String =
        if (showAllActive) ALL_ACTIVE_TITLE else SCREENED_TITLE

    /** Dynamic footer that states which filter produced the list. */
    fun footer(showAllActive: Boolean): String =
        if (showAllActive) ALL_ACTIVE_FOOTER else SCREENED_FOOTER

    /** Dynamic badge counting the rows the chooser currently offers. */
    fun badge(visibleCount: Int): String = "$visibleCount Verified"

    fun of(selectedSymbol: String, coins: List<ScreenedCoin>, liveSpotPrice: Double): String {
        if (selectedSymbol.isBlank()) {
            return if (coins.isEmpty()) SCANNING else SELECT
        }
        val symbol = selectedSymbol.replace("USDT", "")
        val rowPrice = coins.firstOrNull { it.symbol == selectedSymbol }?.lastPrice ?: 0.0
        val price = if (rowPrice > 0.0) rowPrice else liveSpotPrice
        return if (price > 0.0) "$symbol (${formatPrice(price)})" else symbol
    }

    /**
     * The rows the chooser offers under both switches and the type-to-filter query.
     *
     * `showAllActive = false` applies the quant screen (Calmar > 0 and Sharpe > 0) to
     * `screens`; `true` reads the full `activeCoins` universe instead, so coins the
     * quant screen rejected are listed. The ten-dollar cap narrows whichever base is
     * active, and the selected coin is always kept so it cannot vanish on a filter
     * change (C-99). [UniverseCatalog] owns the ordering so the ViewModel and the
     * card cannot drift apart.
     */
    fun visible(
        screens: List<ScreenedCoin>,
        selectedSymbol: String,
        under10Only: Boolean,
        showAllActive: Boolean,
        activeCoins: List<ScreenedCoin> = emptyList(),
        query: String = ""
    ): List<ScreenedCoin> = UniverseCatalog.visible(
        screenedCoins = screens,
        activeCoins = activeCoins,
        selectedSymbol = selectedSymbol,
        under10Only = under10Only,
        showAllActive = showAllActive,
        query = query
    )

    /** Case-insensitive symbol search used by the dropdown and tests. */
    fun matches(rows: List<ScreenedCoin>, query: String): List<ScreenedCoin> {
        val term = query.trim()
        return if (term.isEmpty()) rows
        else rows.filter { it.symbol.contains(term, ignoreCase = true) }
    }

    fun dropdown(
        coins: List<ScreenedCoin>,
        selectedSymbol: String,
        under10Only: Boolean
    ): List<ScreenedCoin> {
        if (!under10Only) return coins
        val under = coins.filter { it.lastPrice <= 10.0 }
        return if (under.any { it.symbol == selectedSymbol }) under
        else coins.filter { it.symbol == selectedSymbol } + under
    }
}

