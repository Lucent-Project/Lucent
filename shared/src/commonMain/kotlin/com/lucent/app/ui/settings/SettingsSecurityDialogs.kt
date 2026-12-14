package com.lucent.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lucent.app.collapseExcessBlankLines
import com.lucent.app.data.AppLock
import com.lucent.app.data.Attachments
import com.lucent.app.data.DocumentExport
import com.lucent.app.data.DoodleExport
import com.lucent.app.data.ExportFormat
import com.lucent.app.data.Note
import com.lucent.app.data.PasswordAttempts
import com.lucent.app.data.Task
import com.lucent.app.i18n.S
import com.lucent.app.platform.LocalPlatformContext
import com.lucent.app.ui.ExportKind
import com.lucent.app.ui.ExportSelectionScreen
import com.lucent.app.ui.LucentGlassAlertDialog
import com.lucent.app.ui.formatTimestamp

@Composable
fun SharedSettingsGateFeedback(
    selfDestructOn: Boolean,
    gateLockedOut: Boolean,
    gateWiping: Boolean,
    gateAttempt: PasswordAttempts.State,
    selfDestructThreshold: Int,
    gateLockedMs: Long,
    gateFailedOnce: Boolean,
    pwFirstRound: Int,
    pwLaterRound: Int
) {
    if (selfDestructOn && !gateLockedOut && !gateWiping &&
        PasswordAttempts.failuresBeforeSelfDestruct(gateAttempt, selfDestructThreshold) in 1..5
    ) {
        Text(S.selfDestructNear, color = Color(0xFFFFB74D), fontSize = 12.sp)
        Spacer(modifier = Modifier.height(4.dp))
    }
    if (gateLockedOut) {
        Text(
            S.lockTryAgainIn(PasswordAttempts.formatRemaining(gateLockedMs)),
            color = Color(0xFFFF8A80),
            fontSize = 13.sp
        )
    } else if (gateFailedOnce) {
        val left = PasswordAttempts.attemptsRemaining(gateAttempt, pwFirstRound, pwLaterRound)
        if (left > 0) {
            Text(S.lockAttemptsLeft(left), color = Color(0xFFFFB74D), fontSize = 13.sp)
        }
    }
}

@Composable
fun SharedAppLockSetupDialog(
    lockPw: String,
    onLockPwChange: (String) -> Unit,
    lockPwConfirm: String,
    onLockPwConfirmChange: (String) -> Unit,
    lockQuestion: String,
    onLockQuestionChange: (String) -> Unit,
    lockAnswer: String,
    onLockAnswerChange: (String) -> Unit,
    lockSetupError: String,
    onLockSetupErrorChange: (String) -> Unit,
    onRequireNoRecoveryWarning: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    LucentGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S.appLockSetupTitle) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(S.appLockSetupBody, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = lockPw,
                    onValueChange = {
                        onLockPwChange(collapseExcessBlankLines(it))
                        onLockSetupErrorChange("")
                    },
                    label = { Text(S.lockPassword) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = lockPwConfirm,
                    onValueChange = {
                        onLockPwConfirmChange(collapseExcessBlankLines(it))
                        onLockSetupErrorChange("")
                    },
                    label = { Text(S.fieldConfirmPassword) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = lockQuestion,
                    onValueChange = {
                        onLockQuestionChange(collapseExcessBlankLines(it))
                        onLockSetupErrorChange("")
                    },
                    label = { Text(S.fieldSecurityQuestionOptional) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = lockAnswer,
                    onValueChange = {
                        onLockAnswerChange(collapseExcessBlankLines(it))
                        onLockSetupErrorChange("")
                    },
                    label = { Text(S.fieldAnswerOptional) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (lockSetupError.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(lockSetupError, color = Color(0xFFFF8A80), fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        lockPw.length < 4 -> onLockSetupErrorChange(S.lockErrTooShort)
                        lockPw != lockPwConfirm -> onLockSetupErrorChange(S.lockErrMismatch)
                        lockQuestion.isNotBlank() && lockAnswer.isBlank() -> onLockSetupErrorChange(S.lockErrNeedAnswer)
                        lockQuestion.isBlank() && lockAnswer.isNotBlank() -> onLockSetupErrorChange(S.lockErrNeedQuestion)
                        lockQuestion.isBlank() && lockAnswer.isBlank() -> onRequireNoRecoveryWarning()
                        else -> onApply()
                    }
                }
            ) {
                Text(S.turnOn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(S.actionCancel)
            }
        }
    )
}

@Composable
fun SharedAppLockDisableDialog(
    disablePw: String,
    onDisablePwChange: (String) -> Unit,
    disableError: String,
    onDisableErrorChange: (String) -> Unit,
    appLockCreds: String,
    gateLockedOut: Boolean,
    gateWiping: Boolean,
    gateFeedback: @Composable () -> Unit,
    onVerified: () -> Unit,
    onFailed: () -> Unit,
    onDismiss: () -> Unit
) {
    LucentGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S.appLockDisableTitle) },
        text = {
            Column {
                Text(S.appLockDisableBody, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = disablePw,
                    onValueChange = {
                        onDisablePwChange(collapseExcessBlankLines(it))
                        onDisableErrorChange("")
                    },
                    label = { Text(S.lockPassword) },
                    singleLine = true,
                    isError = disableError.isNotEmpty(),
                    enabled = !gateLockedOut && !gateWiping,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (disableError.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(disableError, color = Color(0xFFFF8A80), fontSize = 13.sp)
                }
                gateFeedback()
            }
        },
        confirmButton = {
            Button(
                enabled = disablePw.isNotEmpty() && appLockCreds.isNotEmpty() && !gateLockedOut && !gateWiping,
                onClick = {
                    if (AppLock.verifyPassword(appLockCreds, disablePw)) {
                        onVerified()
                    } else {
                        onDisableErrorChange("")
                        onFailed()
                    }
                }
            ) {
                Text(S.turnOff)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(S.actionCancel)
            }
        }
    )
}

@Composable
fun SharedNoRecoveryWarningDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    LucentGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S.noRecoveryTitle) },
        text = { Text(S.noRecoveryBody) },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(S.turnOnAnyway)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(S.addAQuestion)
            }
        }
    )
}

@Composable
fun SharedBlackoutWarningDialog(
    appLockOn: Boolean,
    onRequireAppLock: () -> Unit,
    onEnableBlackout: () -> Unit,
    onDismiss: () -> Unit
) {
    LucentGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S.blackoutWarnTitle) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(S.blackoutWarnBody)
                if (!appLockOn) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(S.blackoutNeedsPassword, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    if (!appLockOn) {
                        onRequireAppLock()
                    } else {
                        onEnableBlackout()
                    }
                }
            ) {
                Text(S.blackoutWarnConfirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(S.actionCancel)
            }
        }
    )
}

@Composable
fun SharedCrashShieldInfoDialog(
    onEnable: () -> Unit,
    onDismiss: () -> Unit
) {
    LucentGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S.crashShieldLimitsTitle) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(S.crashShieldLimitsBody)
            }
        },
        confirmButton = {
            Button(onClick = onEnable) {
                Text(S.turnOn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(S.actionCancel)
            }
        }
    )
}

@Composable
fun SharedOpenLinksWarningDialog(
    onEnable: () -> Unit,
    onDismiss: () -> Unit
) {
    LucentGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S.openLinksWarnTitle) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(S.openLinksWarnBody)
            }
        },
        confirmButton = {
            Button(onClick = onEnable) {
                Text(S.turnOn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(S.actionCancel)
            }
        }
    )
}

@Composable
fun SharedSelfDestructWarningDialog(
    typed: String,
    onTypedChange: (String) -> Unit,
    onEnable: () -> Unit,
    onDismiss: () -> Unit
) {
    val phrase = S.selfDestructConfirmPhrase
    LucentGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S.selfDestructWarnTitle) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(S.selfDestructWarnBody)
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { onTypedChange(collapseExcessBlankLines(it)) },
                    singleLine = true,
                    label = { Text(S.selfDestructConfirmHint(phrase)) }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = typed.trim().equals(phrase, ignoreCase = true),
                onClick = onEnable
            ) {
                Text(S.turnOn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(S.actionCancel)
            }
        }
    )
}

@Composable
fun SharedDangerAuthDialog(
    pw: String,
    onPwChange: (String) -> Unit,
    error: String,
    onErrorChange: (String) -> Unit,
    appLockCreds: String,
    gateLockedOut: Boolean,
    gateWiping: Boolean,
    gateFeedback: @Composable () -> Unit,
    onVerified: () -> Unit,
    onFailed: () -> Unit,
    onDismiss: () -> Unit
) {
    LucentGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S.dangerAuthTitle) },
        text = {
            Column {
                Text(S.dangerAuthBody)
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = pw,
                    onValueChange = {
                        onPwChange(collapseExcessBlankLines(it))
                        onErrorChange("")
                    },
                    label = { Text(S.lockPassword) },
                    singleLine = true,
                    isError = error.isNotEmpty(),
                    enabled = !gateLockedOut && !gateWiping,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(error, color = Color(0xFFFF8A80), fontSize = 13.sp)
                }
                gateFeedback()
            }
        },
        confirmButton = {
            Button(
                enabled = pw.isNotEmpty() && !gateLockedOut && !gateWiping,
                onClick = {
                    if (AppLock.verifyPassword(appLockCreds, pw)) {
                        onVerified()
                    } else {
                        onErrorChange("")
                        onFailed()
                    }
                }
            ) {
                Text(S.actionConfirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(S.actionCancel)
            }
        }
    )
}

@Composable
fun SharedSelectiveExportHost(
    exportKind: ExportKind,
    notesForExport: List<Note>,
    tasksForExport: List<Task>,
    onExportResult: (baseName: String, bytes: ByteArray, format: ExportFormat, asZip: Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalPlatformContext.current
    when (exportKind) {
        ExportKind.NOTES -> ExportSelectionScreen(
            title = S.exportNotesScreenTitle,
            items = notesForExport.filter { it.trashedAt == null },
            id = { it.id },
            label = { it.title },
            subtitle = { formatTimestamp(it.updatedAt) },
            timestamp = { it.updatedAt },
            searchText = { it.title + "\n" + it.body },
            attachmentsOf = { Attachments.parse(it.attachments) },
            doodlesOf = { DoodleExport.canvasesOf(it) },
            onExport = { subset, format, atts, canvases ->
                val doc = DocumentExport.exportNotes(subset, format)
                val canvasFiles = canvases.groupBy { it.ownerId }.flatMap { (ownerId, group) ->
                    val owner = subset.firstOrNull { it.id == ownerId }
                    val title = owner?.title.orEmpty().ifBlank { S.untitled }
                    val name = if (group.size == 1) group.first().fileName
                    else DoodleExport.fileStem(title).ifBlank { S.untitled } + ".pdf"
                    listOf(name to DocumentExport.doodlesPdf(group, title))
                }
                if (atts.isEmpty() && canvasFiles.isEmpty()) {
                    onExportResult("lucent-notes", doc, format, false)
                } else {
                    val bundle = DocumentExport.zipWithAttachments(
                        context, "lucent-notes.${format.extension}", doc, atts, canvasFiles
                    )
                    onExportResult("lucent-notes", bundle, format, true)
                }
            },
            onBack = onBack
        )
        ExportKind.TASKS -> ExportSelectionScreen(
            title = S.exportTasksScreenTitle,
            items = tasksForExport.filter { it.trashedAt == null },
            id = { it.id },
            label = { it.title },
            subtitle = { formatTimestamp(it.createdAt) + if (it.isDone) S.doneSuffix else "" },
            timestamp = { it.createdAt },
            searchText = { it.title + "\n" + it.notes },
            attachmentsOf = { Attachments.parse(it.attachments) },
            onExport = { subset, format, atts, _ ->
                val doc = DocumentExport.exportTasks(subset, format)
                if (atts.isEmpty()) {
                    onExportResult("lucent-tasks", doc, format, false)
                } else {
                    val bundle = DocumentExport.zipWithAttachments(
                        context, "lucent-tasks.${format.extension}", doc, atts
                    )
                    onExportResult("lucent-tasks", bundle, format, true)
                }
            },
            onBack = onBack
        )
    }
}
