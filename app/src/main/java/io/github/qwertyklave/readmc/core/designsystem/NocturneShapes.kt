package io.github.qwertyklave.readmc.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object NocturneShapes {
    val Pill = RoundedCornerShape(percent = 50)
    val Card = RoundedCornerShape(20.dp)
    val Cover = RoundedCornerShape(12.dp)
    val MiniCover = RoundedCornerShape(10.dp)
    val Badge = RoundedCornerShape(8.dp)
}

val NocturneMaterialShapes = Shapes(
    extraSmall = NocturneShapes.Badge,
    small = NocturneShapes.Cover,
    medium = NocturneShapes.Card,
    large = NocturneShapes.Card,
    extraLarge = NocturneShapes.Pill
)
