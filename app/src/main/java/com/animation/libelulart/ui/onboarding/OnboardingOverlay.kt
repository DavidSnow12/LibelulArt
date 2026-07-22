package com.animation.libelulart.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary

/**
 * Full-screen dimmed coach marks for first-run editor gestures (Fase 7).
 */
@Composable
fun OnboardingOverlay(
    steps: List<OnboardingStep> = OnboardingCatalog.editorSteps,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (steps.isEmpty()) {
        onFinished()
        return
    }

    var stepIndex by remember { mutableIntStateOf(0) }
    val step = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val isLast = stepIndex >= steps.lastIndex

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(20f)
            .background(Color.Black.copy(alpha = 0.62f))
            .testTag(UiTestTags.ONBOARDING_OVERLAY)
            .semantics { contentDescription = "Editor onboarding" }
            .clickable(enabled = false) { /* block canvas interaction */ },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(DarkSurface)
                .border(1.dp, DividerColor.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .testTag(UiTestTags.ONBOARDING_CARD),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = step.glyph,
                fontSize = 36.sp,
                modifier = Modifier.testTag(UiTestTags.onboardingStepGlyph(stepIndex))
            )
            Text(
                text = stringResource(step.titleRes),
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(UiTestTags.ONBOARDING_TITLE)
            )
            Text(
                text = stringResource(step.bodyRes),
                color = TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp,
                modifier = Modifier.testTag(UiTestTags.ONBOARDING_BODY)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                steps.indices.forEach { index ->
                    val active = index == stepIndex
                    Box(
                        modifier = Modifier
                            .size(if (active) 9.dp else 7.dp)
                            .clip(CircleShape)
                            .background(if (active) AccentPink else DarkSurfaceVariant)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onFinished,
                    modifier = Modifier.testTag(UiTestTags.ONBOARDING_SKIP)
                ) {
                    Text(
                        text = stringResource(com.animation.libelulart.R.string.onboarding_skip),
                        color = TextSecondary
                    )
                }

                TextButton(
                    onClick = {
                        if (isLast) {
                            onFinished()
                        } else {
                            stepIndex += 1
                        }
                    },
                    modifier = Modifier.testTag(UiTestTags.ONBOARDING_NEXT)
                ) {
                    Text(
                        text = stringResource(
                            if (isLast) {
                                com.animation.libelulart.R.string.onboarding_done
                            } else {
                                com.animation.libelulart.R.string.onboarding_next
                            }
                        ),
                        color = AccentPink,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
