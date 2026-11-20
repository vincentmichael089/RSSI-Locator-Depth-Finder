package io.github.vincentmichael089.rssidepth.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.vincentmichael089.rssidepth.R
import io.github.vincentmichael089.rssidepth.format.LengthUnit

/** Meters or feet for everything shown. Only the display changes; readings and storage stay in meters. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnitSection(unit: LengthUnit, onChange: (LengthUnit) -> Unit, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.units_title), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (u in LengthUnit.entries) {
                    FilterChip(
                        selected = unit == u,
                        onClick = { onChange(u) },
                        label = {
                            Text(stringResource(if (u == LengthUnit.METERS) R.string.units_meters else R.string.units_feet))
                        },
                        modifier = Modifier.heightIn(min = CaptureButtonMinHeight),
                    )
                }
            }
        }
    }
}
