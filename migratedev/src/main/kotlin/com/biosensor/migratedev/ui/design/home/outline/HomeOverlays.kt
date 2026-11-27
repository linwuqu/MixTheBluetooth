package com.biosensor.migratedev.ui.design.home.outline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.selection.DateDropdownContent
import com.biosensor.migratedev.ui.design.component.item.feedback.FeedbackAction
import com.biosensor.migratedev.ui.design.component.item.feedback.FeedbackDialog
import com.biosensor.migratedev.ui.design.component.item.feedback.FeedbackScrim
import com.biosensor.migratedev.ui.design.component.item.selection.PatchDropdownContent
import com.biosensor.migratedev.ui.design.home.model.HomeActions
import com.biosensor.migratedev.ui.design.home.model.HomeDialogUi
import com.biosensor.migratedev.ui.design.home.model.HomeOverlayUi

@Composable
fun HomeOverlay(
    overlay: HomeOverlayUi,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        when (overlay) {
            is HomeOverlayUi.DateDropdown -> DateDropdownContent(
                items = overlay.items,
                onSelect = actions.onSelectDate,
                modifier = Modifier.offset(x = 32.dp, y = 388.dp),
                selectedId = overlay.selectedId,
            )

            is HomeOverlayUi.PatchDropdown -> PatchDropdownContent(
                items = overlay.items,
                onSelect = actions.onSelectPatch,
                modifier = Modifier.offset(x = 168.dp, y = 388.dp),
                selectedId = overlay.selectedId,
            )
        }
    }
}

@Composable
fun HomeDialog(
    dialog: HomeDialogUi,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        FeedbackScrim(onDismiss = actions.onDismissOverlay)
        FeedbackDialog(
            title = dialog.title,
            body = dialog.body,
            primaryAction = FeedbackAction(dialog.primaryLabel, actions.onDialogPrimary),
            modifier = Modifier.offset(x = 24.dp, y = 300.dp),
            secondaryAction = dialog.secondaryLabel?.let { label ->
                FeedbackAction(label, actions.onDialogSecondary)
            },
        )
    }
}
