package com.biosensor.migratedev.ui.design.icon

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.token.AppColors

object AppIcons {
    val Settings: ImageVector = icon("Settings", 24f) {
        fill(
            "M12.001 7.716 C9.634,7.716 7.715,9.635 7.715,12.002 C7.715,14.369 9.634,16.287 12.001,16.287 C14.368,16.287 16.286,14.369 16.286,12.002 C16.284,9.636 14.367,7.719 12.001,7.716 Z M12.001 14.859 C10.423,14.859 9.144,13.58 9.144,12.002 C9.144,10.424 10.423,9.145 12.001,9.145 C13.579,9.145 14.858,10.424 14.858,12.002 C14.858,13.58 13.579,14.859 12.001,14.859 Z M21.816 10.146 C21.776,9.942 21.649,9.766 21.469,9.664 L18.806 8.146 L18.795 5.144 C18.794,4.935 18.702,4.737 18.542,4.602 C17.576,3.784 16.464,3.158 15.264,2.756 C15.073,2.691 14.863,2.711 14.687,2.809 L12.001 4.31 L9.312 2.806 C9.135,2.707 8.926,2.688 8.734,2.753 C7.535,3.157 6.424,3.786 5.459,4.605 C5.3,4.74 5.208,4.938 5.207,5.147 L5.193 8.151 L2.53 9.669 C2.35,9.772 2.223,9.948 2.183,10.151 C1.939,11.376 1.939,12.637 2.183,13.862 C2.223,14.065 2.35,14.241 2.53,14.344 L5.193 15.861 L5.204 18.863 C5.205,19.072 5.297,19.271 5.457,19.406 C6.423,20.223 7.535,20.849 8.735,21.251 C8.926,21.316 9.136,21.297 9.312,21.199 L12.001 19.693 L14.69 21.198 C14.796,21.257 14.916,21.288 15.038,21.287 C15.116,21.287 15.194,21.274 15.268,21.249 C16.466,20.845 17.578,20.217 18.542,19.399 C18.702,19.264 18.794,19.066 18.795,18.857 L18.808 15.853 L21.472 14.335 C21.652,14.232 21.779,14.056 21.819,13.853 C22.061,12.629 22.06,11.369 21.816,10.146 Z M20.477 13.263 L17.926 14.713 C17.815,14.777 17.722,14.869 17.658,14.981 C17.607,15.07 17.552,15.165 17.497,15.254 C17.426,15.367 17.388,15.497 17.388,15.63 L17.375 18.509 C16.689,19.048 15.925,19.478 15.11,19.786 L12.537 18.352 C12.43,18.293 12.31,18.262 12.187,18.263 L12.17 18.263 C12.062,18.263 11.954,18.263 11.845,18.263 C11.718,18.26 11.591,18.291 11.479,18.352 L8.905 19.79 C8.087,19.484 7.321,19.056 6.633,18.519 L6.624 15.644 C6.623,15.511 6.585,15.381 6.515,15.268 C6.459,15.178 6.405,15.089 6.354,14.995 C6.291,14.881 6.198,14.787 6.086,14.721 L3.533 13.267 C3.401,12.431 3.401,11.58 3.533,10.744 L6.079 9.29 C6.191,9.227 6.283,9.134 6.347,9.023 C6.399,8.933 6.453,8.839 6.508,8.749 C6.579,8.637 6.617,8.507 6.617,8.374 L6.631 5.494 C7.316,4.956 8.08,4.525 8.896,4.218 L11.465 5.651 C11.577,5.713 11.703,5.744 11.831,5.741 C11.939,5.741 12.048,5.741 12.156,5.741 C12.284,5.744 12.41,5.713 12.522,5.651 L15.097 4.214 C15.914,4.519 16.68,4.948 17.368,5.485 L17.378 8.359 C17.379,8.493 17.416,8.623 17.487,8.736 C17.542,8.825 17.597,8.915 17.648,9.009 C17.711,9.123 17.803,9.217 17.916,9.282 L20.469 10.737 C20.603,11.573 20.604,12.426 20.473,13.263 L20.477 13.263 Z",
        )
    }

    val Clock: ImageVector = icon("Clock", 24f) {
        fill(
            "M12 2 C6.477,2 2,6.477 2,12 C2,17.523 6.477,22 12,22 C17.523,22 22,17.523 22,12 C21.994,6.48 17.52,2.006 12,2 Z M12 20.462 C7.327,20.462 3.538,16.673 3.538,12 C3.538,7.327 7.327,3.538 12,3.538 C16.673,3.538 20.462,7.327 20.462,12 C20.456,16.671 16.671,20.456 12,20.462 Z M18.154 12 C18.154,12.425 17.809,12.769 17.385,12.769 L12 12.769 C11.575,12.769 11.231,12.425 11.231,12 L11.231 6.615 C11.231,6.191 11.575,5.846 12,5.846 C12.425,5.846 12.769,6.191 12.769,6.615 L12.769 11.231 L17.385 11.231 C17.809,11.231 18.154,11.575 18.154,12 Z",
        )
    }

    val Calendar: ImageVector = icon("Calendar", 24f) {
        fill(
            "M19.693 3.538 L17.385 3.538 L17.385 2.769 C17.385,2.344 17.041,2 16.616,2 C16.191,2 15.847,2.344 15.847,2.769 L15.847 3.538 L8.155 3.538 L8.155 2.769 C8.155,2.344 7.81,2 7.385,2 C6.961,2 6.616,2.344 6.616,2.769 L6.616 3.538 L4.308 3.538 C3.459,3.538 2.77,4.227 2.77,5.077 L2.77 20.462 C2.77,21.311 3.459,22 4.308,22 L19.693 22 C20.543,22 21.232,21.311 21.232,20.462 L21.232 5.077 C21.232,4.227 20.543,3.538 19.693,3.538 Z M6.616 5.077 L6.616 5.846 C6.616,6.271 6.961,6.615 7.385,6.615 C7.81,6.615 8.155,6.271 8.155,5.846 L8.155 5.077 L15.847 5.077 L15.847 5.846 C15.847,6.271 16.191,6.615 16.616,6.615 C17.041,6.615 17.385,6.271 17.385,5.846 L17.385 5.077 L19.693 5.077 L19.693 8.154 L4.308 8.154 L4.308 5.077 L6.616 5.077 Z M19.693 20.462 L4.308 20.462 L4.308 9.692 L19.693 9.692 L19.693 20.462 Z",
        )
    }

    val ChevronDown: ImageVector = icon("ChevronDown", 12f) {
        fill(
            "M9.893 4.441 L6.257 8.077 C6.189,8.146 6.097,8.184 6,8.184 C5.903,8.184 5.811,8.146 5.743,8.077 L2.107 4.441 C1.964,4.299 1.964,4.069 2.107,3.927 C2.249,3.784 2.479,3.784 2.621,3.927 L6 7.306 L9.379 3.927 C9.521,3.784 9.751,3.784 9.893,3.927 C10.036,4.069 10.036,4.299 9.893,4.441 Z",
        )
    }

    val ChevronRight: ImageVector = icon("ChevronRight", 12f) {
        stroke("M4 2 L8 6 L4 10", 1.2f)
    }

    val Signal: ImageVector = icon("Signal", 12f) {
        stroke(
            "M10.444 1 L10.444 11 M7.389 3.778 L7.389 11 M4.611 6.556 L4.611 11 M1.556 9.333 L1.556 11",
            1.2f,
        )
    }

    val Battery: ImageVector = icon("Battery", 12f) {
        stroke(
            "M9.095 3.619 L1.476 3.619 C1.213,3.619 1,3.832 1,4.095 L1 7.905 C1,8.168 1.213,8.381 1.476,8.381 L9.095 8.381 C9.358,8.381 9.571,8.168 9.571,7.905 L9.571 4.095 C9.571,3.832 9.358,3.619 9.095,3.619",
            1.2f,
        )
        fill(
            "M10.048 5.048 L10.524 5.048 C10.787,5.048 11,5.261 11,5.524 L11 6.476 C11,6.739 10.787,6.952 10.524,6.952 L10.048 6.952 L10.048 5.048 Z",
        )
    }

    val Expand: ImageVector = icon("Expand", 24f) {
        fill(
            "M22 2.909 L22 8.364 C22,8.866 21.593,9.273 21.091,9.273 C20.589,9.273 20.182,8.866 20.182,8.364 L20.182 5.103 L14.461 10.825 C14.106,11.18 13.53,11.18 13.175,10.825 C12.82,10.47 12.82,9.894 13.175,9.539 L18.897 3.818 L15.636 3.818 C15.134,3.818 14.727,3.411 14.727,2.909 C14.727,2.407 15.134,2 15.636,2 L21.091 2 C21.593,2 22,2.407 22,2.909 Z M9.539 13.175 L3.818 18.897 L3.818 15.636 C3.818,15.134 3.411,14.727 2.909,14.727 C2.407,14.727 2,15.134 2,15.636 L2 21.091 C2,21.593 2.407,22 2.909,22 L8.364 22 C8.866,22 9.273,21.593 9.273,21.091 C9.273,20.589 8.866,20.182 8.364,20.182 L5.103 20.182 L10.825 14.461 C11.18,14.106 11.18,13.53 10.825,13.175 C10.47,12.82 9.894,12.82 9.539,13.175 Z",
        )
    }

    val PatchPlaceholder: ImageVector = icon("PatchPlaceholder", 24f) {
        fill(
            "M4.5 2 L19.5 2 C20.881,2 22,3.119 22,4.5 L22 19.5 C22,20.881 20.881,22 19.5,22 L4.5 22 C3.119,22 2,20.881 2,19.5 L2 4.5 C2,3.119 3.119,2 4.5,2 Z",
        )
    }

    val GlucoseArrowInRange: ImageVector = icon("GlucoseArrowInRange", 24f) {
        stroke("M2 12 L22 12 M16 6 L22 12 L16 18", 1.5f)
    }

    val GlucoseArrowHigh: ImageVector = icon("GlucoseArrowHigh", 24f) {
        stroke("M4 20 L20 4 M10 4 L20 4 L20 14", 1.5f)
    }

    val GlucoseArrowLow: ImageVector = icon("GlucoseArrowLow", 24f) {
        stroke("M4 4 L20 20 M10 20 L20 20 L20 10", 1.5f)
    }

    val ChevronLeft: ImageVector = icon("ChevronLeft", 12f) {
        stroke("M8 2 L4 6 L8 10", 1.2f)
    }

    val Bluetooth: ImageVector = icon("Bluetooth", 24f) {
        stroke("M7 7 L17 17 L12 21 L12 3 L17 7 L7 17", 1.8f)
    }

    val Refresh: ImageVector = icon("Refresh", 24f) {
        stroke("M20 11a8 8 0 1 0-2.3 6.5", 1.8f)
        stroke("M20 5v6h-6", 1.8f)
    }

    val Check: ImageVector = icon("Check", 24f) {
        stroke("M4.5 12.5 L9.5 17.5 L19.5 6.5", 2.2f)
    }

    val Chart: ImageVector = icon("Chart", 24f) {
        stroke("M5 4v15h15", 1.6f)
        stroke("M7.5 14.5l4-5 3 3 4-6", 1.6f)
    }
}

private fun icon(
    name: String,
    size: Float,
    block: ImageVector.Builder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = size.dp,
    defaultHeight = size.dp,
    viewportWidth = size,
    viewportHeight = size,
).apply(block).build()

private fun ImageVector.Builder.fill(pathData: String) {
    addPath(
        pathData = addPathNodes(pathData),
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.NonZero,
    )
}

private fun ImageVector.Builder.stroke(pathData: String, width: Float) {
    addPath(
        pathData = addPathNodes(pathData),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB)
@Composable
private fun AppIconsPreview() {
    Column(
        modifier = Modifier
            .background(AppColors.page)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.Settings, null, Modifier.size(24.dp), AppColors.icon)
            Icon(AppIcons.Clock, null, Modifier.size(24.dp), AppColors.icon)
            Icon(AppIcons.Calendar, null, Modifier.size(24.dp), AppColors.icon)
            Icon(AppIcons.Expand, null, Modifier.size(24.dp), AppColors.iconExpand)
            Icon(AppIcons.PatchPlaceholder, null, Modifier.size(24.dp), AppColors.placeholder)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.ChevronDown, null, Modifier.size(12.dp), AppColors.icon)
            Icon(AppIcons.ChevronRight, null, Modifier.size(12.dp), AppColors.icon)
            Icon(AppIcons.Signal, null, Modifier.size(12.dp), AppColors.textPrimary)
            Icon(AppIcons.Battery, null, Modifier.size(12.dp), AppColors.textPrimary)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.GlucoseArrowInRange, null, Modifier.size(24.dp), AppColors.textPrimary)
            Icon(AppIcons.GlucoseArrowHigh, null, Modifier.size(24.dp), AppColors.textPrimary)
            Icon(AppIcons.GlucoseArrowLow, null, Modifier.size(24.dp), AppColors.textPrimary)
        }
    }
}
