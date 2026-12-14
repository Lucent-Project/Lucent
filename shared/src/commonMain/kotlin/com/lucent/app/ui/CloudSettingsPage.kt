package com.lucent.app.ui

import com.lucent.app.data.createAppDatabase
import kotlin.time.Clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CloudDownload
import com.lucent.app.ui.LucentGlassAlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.lucent.app.platform.LocalPlatformContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lucent.app.data.AppDatabase
import com.lucent.app.data.BackupManager
import com.lucent.app.data.CloudSync
import com.lucent.app.data.BackupCrypto
import com.lucent.app.data.BackupRecovery
import com.lucent.app.data.CloudPasswordCodec
import com.lucent.app.data.secureRandomBytes
import com.lucent.app.platform.getCacheDir
import com.lucent.app.data.SettingsCache
import com.lucent.app.data.SettingsRepository
import com.lucent.app.i18n.S
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

@Composable
fun CloudSettingsPage(
    repo: SettingsRepository,
    showToast: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    val onGradient = LocalOnGradient.current
    val onGradientMuted = LocalOnGradientMuted.current

    val enabled by repo.cloudEnabled.collectAsState(initial = SettingsCache.cloudEnabled)
    val provider by repo.cloudProvider.collectAsState(initial = SettingsCache.cloudProvider)
    val url by repo.cloudUrl.collectAsState(initial = SettingsCache.cloudUrl)
    val user by repo.cloudUser.collectAsState(initial = SettingsCache.cloudUser)
    val folder by repo.cloudFolder.collectAsState(initial = SettingsCache.cloudFolder)
    val autoUpload by repo.cloudAutoBackup.collectAsState(initial = SettingsCache.cloudAutoBackup)
    val storedPw by repo.cloudPasswordEnc.collectAsState(initial = SettingsCache.cloudPasswordEnc)

    var urlDraft by remember { mutableStateOf(SettingsCache.cloudUrl) }
    var userDraft by remember { mutableStateOf(SettingsCache.cloudUser) }
    var pwDraft by remember {
        mutableStateOf(CloudPasswordCodec.decodeLocal(SettingsCache.cloudPasswordEnc))
    }
    var folderDraft by remember { mutableStateOf(SettingsCache.cloudFolder.ifBlank { "Lucent" }) }
    var testing by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    var cloudList by remember { mutableStateOf<List<String>?>(null) }
    var pickedBackup by remember { mutableStateOf<String?>(null) }
    var uploadPasswordPrompt by remember { mutableStateOf(false) }
    var uploadPasswordDraft by remember { mutableStateOf("") }
    var restorePasswordFor by remember { mutableStateOf<Pair<String, Path>?>(null) }
    var restorePasswordDraft by remember { mutableStateOf("") }
    var uploadBusyState by remember { mutableStateOf(false) }

    fun stagingFile(prefix: String): Path {
        val dir = context.getCacheDir().toString().toPath()
        FileSystem.SYSTEM.createDirectories(dir)
        return dir / "$prefix-${Clock.System.now().toEpochMilliseconds()}.lcb.tmp"
    }

    fun runUpload(cfg: CloudSync.Config, oneOffPassword: String?) {
        uploadBusyState = true
        scope.launch {
            val staging = stagingFile("cloud-upload")
            val r = runCatching {
                val db = createAppDatabase(context)
                val saved = if (oneOffPassword.isNullOrEmpty()) repo.autoBackupPasswordsOnce() else emptyList()
                FileSystem.SYSTEM.sink(staging).use { out ->
                    if (saved.isNotEmpty()) {
                        val q = repo.autoBackupRecoveryQuestionOnce()
                        val a = repo.autoBackupRecoveryAnswerOnce()
                        val dek = secureRandomBytes(32)
                        val envelope = if (q.isNotBlank() && a.isNotBlank()) BackupRecovery.createForKey(q, a, dek) else null
                        BackupManager.exportEncrypted(context, db, repo, out, password = null, passwords = saved, recovery = envelope, dek = dek)
                    } else {
                        require(!oneOffPassword.isNullOrEmpty()) { S.cloudUploadNeedsPassword }
                        BackupManager.exportEncrypted(context, db, repo, out, oneOffPassword)
                    }
                }
                CloudSync.uploadFile(cfg, "lucent-backup-${Clock.System.now().toEpochMilliseconds()}.lcb", staging).getOrThrow()
            }
            runCatching { FileSystem.SYSTEM.delete(staging) }
            uploadBusyState = false
            showToast(r.fold(
                onSuccess = { S.cloudBackupNowDone },
                onFailure = { S.cloudBackupNowFailed + (it.message ?: "?") }
            ))
        }
    }

    fun runRestore(name: String, staged: Path, password: String?) {
        scope.launch {
            val r = runCatching {
                val db = createAppDatabase(context)
                val source = BackupManager.fileSource(staged)
                val preview = BackupManager.inspect(context, source, password)
                BackupManager.commit(context, db, repo, preview, source = source)
            }
            val wrongPassword = r.exceptionOrNull() is BackupCrypto.WrongPasswordException
            if (wrongPassword) {
                restorePasswordDraft = ""
                restorePasswordFor = name to staged
            } else {
                runCatching { FileSystem.SYSTEM.delete(staged) }
            }
            showToast(r.fold(
                onSuccess = { S.cloudRestoreDone },
                onFailure = { S.cloudBackupNowFailed + (it.message ?: "?") }
            ))
        }
    }

    LaunchedEffect(url, user, folder, storedPw) {
        if (urlDraft.isEmpty() && url.isNotEmpty()) urlDraft = url
        if (userDraft.isEmpty() && user.isNotEmpty()) userDraft = user
        if (folderDraft.isEmpty() && folder.isNotEmpty()) folderDraft = folder
        if (pwDraft.isEmpty() && storedPw.isNotEmpty()) {
            pwDraft = CloudPasswordCodec.decodeLocal(storedPw)
        }
    }

    fun config(): CloudSync.Config? {
        val u = urlDraft.trim()
        if (u.isBlank() || userDraft.isBlank() || pwDraft.isBlank()) return null
        return CloudSync.Config(
            url = u,
            user = userDraft.trim(),
            password = pwDraft,
            folder = folderDraft.trim().ifBlank { "Lucent" }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = onGradient)
            }
            Text(S.cloudTitle, color = onGradient, fontSize = 20.sp)
        }
        Spacer(modifier = Modifier.height(12.dp))

        Column(modifier = Modifier.fillMaxWidth().frostedGlass().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Cloud, contentDescription = null, tint = onGradientMuted)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(S.cloudEnableTitle, color = onGradient, fontSize = 16.sp)
                    Text(S.cloudEnableSub, color = onGradientMuted, fontSize = 13.sp)
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        SettingsCache.cloudEnabled = it
                        scope.launch { repo.setCloudEnabled(it) }
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        if (enabled) {
            Column(modifier = Modifier.fillMaxWidth().frostedGlass().padding(16.dp)) {
                Text(S.cloudProviderTitle, color = onGradient, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CloudSync.PRESETS.forEach { (name, presetUrl) ->
                        FilterChip(
                            selected = provider == name,
                            onClick = {
                                val switching = provider != name
                                scope.launch {
                                    SettingsCache.cloudProvider = name
                                    repo.setCloudProvider(name)
                                    if (presetUrl.isNotBlank()) {
                                        val current = urlDraft.trim()
                                        val isAnotherPreset = CloudSync.PRESETS.any {
                                            it.second.isNotBlank() && current == it.second
                                        }
                                        if (current.isBlank() || isAnotherPreset) {
                                            urlDraft = presetUrl
                                            SettingsCache.cloudUrl = presetUrl
                                            repo.setCloudUrl(presetUrl)
                                        }
                                    } else if (name == "Custom" && switching) {
                                        urlDraft = ""
                                        SettingsCache.cloudUrl = ""
                                        repo.setCloudUrl("")
                                    }
                                }
                            },
                            label = { Text(if (name == "Custom") S.cloudCustomProvider else name) }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            Column(modifier = Modifier.fillMaxWidth().frostedGlass().padding(16.dp)) {
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = {
                        urlDraft = com.lucent.app.collapseExcessBlankLines(it)
                        scope.launch {
                            SettingsCache.cloudUrl = urlDraft
                            repo.setCloudUrl(urlDraft)
                        }
                    },
                    label = { Text(S.cloudUrlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = userDraft,
                    onValueChange = {
                        userDraft = com.lucent.app.collapseExcessBlankLines(it)
                        scope.launch {
                            SettingsCache.cloudUser = userDraft
                            repo.setCloudUser(userDraft)
                        }
                    },
                    label = { Text(S.cloudUserLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = pwDraft,
                    onValueChange = {
                        pwDraft = com.lucent.app.collapseExcessBlankLines(it)
                        scope.launch {
                            val encoded = CloudPasswordCodec.encodeLocal(pwDraft)
                            SettingsCache.cloudPasswordEnc = encoded
                            repo.setCloudPasswordEnc(encoded)
                        }
                    },
                    label = { Text(S.cloudPasswordLabel) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = folderDraft,
                    onValueChange = {
                        folderDraft = com.lucent.app.collapseExcessBlankLines(it)
                        scope.launch {
                            SettingsCache.cloudFolder = folderDraft
                            repo.setCloudFolder(folderDraft)
                        }
                    },
                    label = { Text(S.cloudFolderLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    enabled = !testing && config() != null,
                    onClick = {
                        val cfg = config() ?: return@TextButton
                        testing = true
                        scope.launch {
                            val r = CloudSync.test(cfg)
                            testing = false
                            showToast(r.fold(
                                onSuccess = { it },
                                onFailure = { S.cloudTestRunning.removeSuffix("…") + ": " + (it.message ?: "?") }
                            ))
                        }
                    }
                ) {
                    Text(if (testing) S.cloudTestRunning else S.cloudTestButton)
                }
                if (config() == null) {
                    Text(S.cloudNeedsConfig, color = onGradientMuted, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            Column(modifier = Modifier.fillMaxWidth().frostedGlass().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(S.cloudAutoBackupTitle, color = onGradient, fontSize = 15.sp)
                        Text(S.cloudAutoBackupSub, color = onGradientMuted, fontSize = 13.sp)
                    }
                    Switch(
                        checked = autoUpload,
                        onCheckedChange = {
                            SettingsCache.cloudAutoBackup = it
                            scope.launch { repo.setCloudAutoBackup(it) }
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            Column(modifier = Modifier.fillMaxWidth().frostedGlass().padding(16.dp)) {
                TextButton(
                    enabled = enabled && config() != null && !uploadBusyState,
                    onClick = {
                        val cfg = config() ?: return@TextButton
                        scope.launch {
                            if (repo.autoBackupPasswordsOnce().isNotEmpty()) {
                                runUpload(cfg, null)
                            } else {
                                uploadPasswordDraft = ""
                                uploadPasswordPrompt = true
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (uploadBusyState) S.cloudTestRunning else S.cloudBackupNow)
                }
                TextButton(
                    enabled = enabled && config() != null && !restoring,
                    onClick = {
                        val cfg = config() ?: return@TextButton
                        restoring = true
                        scope.launch {
                            val r = CloudSync.list(cfg)
                            restoring = false
                            r.fold(
                                onSuccess = {
                                    if (it.isEmpty()) showToast(S.cloudRestoreEmpty) else cloudList = it
                                },
                                onFailure = {
                                    showToast(S.cloudBackupNowFailed + (it.message ?: "?"))
                                }
                            )
                        }
                    }
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (restoring) S.cloudTestRunning else S.cloudRestore)
                }
            }
        }
    }

    cloudList?.let { files ->
        LucentGlassAlertDialog(
            onDismissRequest = { cloudList = null },
            title = { Text(S.cloudRestorePick) },
            text = {
                Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    files.forEach { name ->
                        TextButton(onClick = {
                            cloudList = null
                            pickedBackup = name
                        }) {
                            Text(name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { cloudList = null }) { Text(S.actionCancel) } }
        )
    }

    pickedBackup?.let { name ->
        LucentGlassAlertDialog(
            onDismissRequest = { pickedBackup = null },
            title = { Text(S.cloudRestore) },
            text = { Text(S.cloudRestoreConfirm(name)) },
            confirmButton = {
                TextButton(onClick = {
                    val cfg = config() ?: run {
                        pickedBackup = null
                        return@TextButton
                    }
                    pickedBackup = null
                    scope.launch {
                        val staged = stagingFile("cloud-restore")
                        val downloaded = CloudSync.downloadToPath(cfg, name, staged)
                        val failure = downloaded.exceptionOrNull()
                        if (failure != null) {
                            runCatching { FileSystem.SYSTEM.delete(staged) }
                            showToast(S.cloudBackupNowFailed + (failure.message ?: "?"))
                            return@launch
                        }
                        val needsPassword = BackupManager.peekPasswordRequirement(BackupManager.fileSource(staged))?.needsPassword == true
                        if (needsPassword) {
                            restorePasswordDraft = ""
                            restorePasswordFor = name to staged
                        } else {
                            runRestore(name, staged, null)
                        }
                    }
                }) { Text(S.actionConfirm) }
            },
            dismissButton = { TextButton(onClick = { pickedBackup = null }) { Text(S.actionCancel) } }
        )
    }

    if (uploadPasswordPrompt) {
        LucentGlassAlertDialog(
            onDismissRequest = { uploadPasswordPrompt = false },
            title = { Text(S.cloudBackupNow) },
            text = {
                Column {
                    Text(S.cloudUploadNeedsPassword)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = uploadPasswordDraft,
                        onValueChange = { uploadPasswordDraft = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = uploadPasswordDraft.isNotEmpty(),
                    onClick = {
                        val cfg = config()
                        val pw = uploadPasswordDraft
                        uploadPasswordPrompt = false
                        uploadPasswordDraft = ""
                        if (cfg != null) runUpload(cfg, pw)
                    }
                ) { Text(S.actionConfirm) }
            },
            dismissButton = { TextButton(onClick = { uploadPasswordPrompt = false }) { Text(S.actionCancel) } }
        )
    }

    restorePasswordFor?.let { (name, staged) ->
        LucentGlassAlertDialog(
            onDismissRequest = {
                restorePasswordFor = null
                runCatching { FileSystem.SYSTEM.delete(staged) }
            },
            title = { Text(S.cloudRestore) },
            text = {
                Column {
                    Text(S.cloudPasswordPrompt)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = restorePasswordDraft,
                        onValueChange = { restorePasswordDraft = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = restorePasswordDraft.isNotEmpty(),
                    onClick = {
                        val pw = restorePasswordDraft
                        restorePasswordFor = null
                        restorePasswordDraft = ""
                        runRestore(name, staged, pw)
                    }
                ) { Text(S.actionConfirm) }
            },
            dismissButton = {
                TextButton(onClick = {
                    restorePasswordFor = null
                    runCatching { FileSystem.SYSTEM.delete(staged) }
                }) { Text(S.actionCancel) }
            }
        )
    }
}
