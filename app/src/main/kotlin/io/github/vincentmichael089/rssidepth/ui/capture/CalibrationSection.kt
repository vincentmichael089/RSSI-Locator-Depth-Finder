package io.github.vincentmichael089.rssidepth.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.vincentmichael089.rssidepth.R
import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel
import io.github.vincentmichael089.rssidepth.settings.CalibrationInput
import io.github.vincentmichael089.rssidepth.settings.CalibrationPreset
import io.github.vincentmichael089.rssidepth.settings.CalibrationRules
import java.util.Locale

/** "-59" for whole numbers, otherwise the plain decimal. */
internal fun txPowerText(value: Double): String =
    if (value % 1.0 == 0.0) String.format(Locale.US, "%.0f", value) else value.toString()

/** "2.0", "2.7", "2.75". */
internal fun exponentText(value: Double): String =
    if ((value * 10.0) % 1.0 == 0.0) String.format(Locale.US, "%.1f", value) else value.toString()

/**
 * Distance calibration: the signal at 1 m and the path-loss exponent. A typed value is applied as
 * soon as it is valid; an invalid one shows a message and the last valid value stays in use.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalibrationSection(
    calibration: RssiDistanceModel,
    onChange: (txPower: Double, pathLossExponent: Double) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var txText by rememberSaveable { mutableStateOf(txPowerText(calibration.txPower)) }
    var nText by rememberSaveable { mutableStateOf(exponentText(calibration.pathLossExponent)) }
    val txInput = CalibrationRules.parseTxPower(txText)
    val nInput = CalibrationRules.parseExponent(nText)

    // A change made elsewhere (preset, reset) replaces the text; typing never loops back here.
    LaunchedEffect(calibration.txPower) {
        if ((CalibrationRules.parseTxPower(txText) as? CalibrationInput.Valid)?.value != calibration.txPower) {
            txText = txPowerText(calibration.txPower)
        }
    }
    LaunchedEffect(calibration.pathLossExponent) {
        if ((CalibrationRules.parseExponent(nText) as? CalibrationInput.Valid)?.value != calibration.pathLossExponent) {
            nText = exponentText(calibration.pathLossExponent)
        }
    }

    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.calibration_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.calibration_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val preset = CalibrationRules.presetFor(calibration.pathLossExponent)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in CalibrationPreset.entries) {
                    FilterChip(
                        selected = preset == p,
                        onClick = {
                            nText = exponentText(p.pathLossExponent)
                            onChange(calibration.txPower, p.pathLossExponent)
                        },
                        label = {
                            Text(
                                stringResource(
                                    if (p == CalibrationPreset.OPEN_AIR) R.string.calibration_preset_open else R.string.calibration_preset_rubble,
                                    exponentText(p.pathLossExponent),
                                ),
                            )
                        },
                        modifier = Modifier.heightIn(min = CaptureButtonMinHeight),
                    )
                }
                FilterChip(
                    selected = preset == null,
                    onClick = {},
                    enabled = preset == null,
                    label = { Text(stringResource(R.string.calibration_preset_custom)) },
                    modifier = Modifier.heightIn(min = CaptureButtonMinHeight),
                )
            }

            OutlinedTextField(
                value = txText,
                onValueChange = {
                    txText = it
                    (CalibrationRules.parseTxPower(it) as? CalibrationInput.Valid)?.let { v ->
                        onChange(v.value, calibration.pathLossExponent)
                    }
                },
                label = { Text(stringResource(R.string.calibration_tx_label)) },
                singleLine = true,
                isError = txInput is CalibrationInput.Invalid,
                supportingText = {
                    if (txInput is CalibrationInput.Invalid) {
                        Text(
                            stringResource(
                                R.string.calibration_tx_error,
                                txPowerText(CalibrationRules.TX_POWER_MIN), txPowerText(CalibrationRules.TX_POWER_MAX),
                                txPowerText(calibration.txPower),
                            ),
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = nText,
                onValueChange = {
                    nText = it
                    (CalibrationRules.parseExponent(it) as? CalibrationInput.Valid)?.let { v ->
                        onChange(calibration.txPower, v.value)
                    }
                },
                label = { Text(stringResource(R.string.calibration_n_label)) },
                singleLine = true,
                isError = nInput is CalibrationInput.Invalid,
                supportingText = {
                    if (nInput is CalibrationInput.Invalid) {
                        Text(
                            stringResource(
                                R.string.calibration_n_error,
                                exponentText(CalibrationRules.EXPONENT_MIN), exponentText(CalibrationRules.EXPONENT_MAX),
                                exponentText(calibration.pathLossExponent),
                            ),
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = {
                    txText = txPowerText(RssiDistanceModel.DEFAULT_TX_POWER)
                    nText = exponentText(RssiDistanceModel.DEFAULT_PATH_LOSS_EXPONENT)
                    onReset()
                },
                modifier = Modifier.heightIn(min = CaptureButtonMinHeight),
            ) { Text(stringResource(R.string.calibration_reset)) }
        }
    }
}
