package com.termux.app.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.termux.R
import com.termux.app.styling.ColorScheme
import com.termux.app.ui.settings.LocalizedNames

/**
 * The palette picker, as a horizontal strip of swatches.
 *
 * Inline rather than behind a separate screen. The palette is one decision with an immediate visual
 * consequence, so it deserves a control you can try rather than a row that navigates away and back: a
 * screen of its own meant the user had to remember what the current page looked like before choosing,
 * and it is also where the two copies of this screen drifted apart — the standalone styling screen and
 * this one disagreed about the font-size range, because each owned its own copy of the control.
 *
 * Each swatch draws the palette's own background, its foreground text and its first eight ANSI colours,
 * so what is being chosen is visible in the chooser.
 */
@Composable
fun ColorSchemeStrip(
    schemes: List<ColorScheme>,
    selectedName: String?,
    onSelected: (ColorScheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(schemes, key = { it.name }) { scheme ->
            ColorSchemeSwatch(
                scheme = scheme,
                isSelected = scheme.name == selectedName,
                onClick = { onSelected(scheme) },
            )
        }
    }
}

@Composable
private fun ColorSchemeSwatch(
    scheme: ColorScheme,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val label = LocalizedNames.colorSchemeNameRes(scheme.name)
        ?.let { stringResource(it) }
        ?: scheme.name

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(84.dp)
            .clickable(onClick = onClick)
            .padding(2.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            2.dp,
                            MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(8.dp),
                        )
                    } else {
                        Modifier
                    },
                )
                // The palette's own background, so the swatch is the palette and not a description of it.
                .background(Color(scheme.background), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    "Aa",
                    color = Color(scheme.foreground),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (i in 1..4) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(Color(scheme.getColor(i)), RoundedCornerShape(1.dp)),
                        )
                    }
                }
            }

            // The checkmark carries the selection as well as the border, because a border alone is
            // ambiguous when a palette's own background is close to the accent colour.
            if (isSelected) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = stringResource(R.string.action_selected),
                    tint = Color(scheme.foreground),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(12.dp),
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
        )
    }
}

/**
 * The label and the row wrapper for an inline control that has no switch or slider of its own.
 *
 * Same left inset as the switch and slider rows, so the three line up down the card.
 */
@Composable
fun SettingsInlineBlock(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}
