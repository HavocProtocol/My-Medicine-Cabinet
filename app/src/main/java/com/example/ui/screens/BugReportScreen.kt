package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.services.BugReportAttachmentProcessor
import com.example.services.BugReportCategory
import com.example.services.BugReportScreenshotAttachment
import com.example.services.BugReportService
import com.example.services.BugReportSubmissionRequest
import com.example.services.BugReportSubmissionResult
import com.example.services.DiagnosticCollector
import com.example.services.DiagnosticLogManager
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BugReportScreen(
    onBack: () -> Unit,
    originScreen: String = DiagnosticLogManager.currentScreenRoute,
    customBugReportService: BugReportService? = null,
    initialScreenshots: List<BugReportScreenshotAttachment> = emptyList()
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val bugReportService = remember(customBugReportService) {
        customBugReportService ?: BugReportService()
    }

    var selectedCategory by remember { mutableStateOf(BugReportCategory.BUG_UNEXPECTED_BEHAVIOR) }
    var shortDescription by remember { mutableStateOf("") }
    var detailedDescription by remember { mutableStateOf("") }
    var screenshots by remember { mutableStateOf(initialScreenshots) }
    var replacingIndex by remember { mutableStateOf<Int?>(null) }
    var attachmentError by remember { mutableStateOf<String?>(null) }

    var showDiagnosticsPreview by remember { mutableStateOf(false) }
    var consentConfirmed by remember { mutableStateOf(false) }

    var shortDescriptionError by remember { mutableStateOf(false) }
    var consentError by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submissionErrorBanner by remember { mutableStateOf<String?>(null) }
    var submittedResult by remember { mutableStateOf<BugReportSubmissionResult?>(null) }
    var pendingIdempotencyKey by remember { mutableStateOf(UUID.randomUUID().toString()) }

    val diagnostics = remember(originScreen) {
        DiagnosticCollector.collect(context = context, currentScreen = originScreen)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                attachmentError = null
                val processed = BugReportAttachmentProcessor.processUri(context, uri)
                processed.onSuccess { attachment ->
                    val targetIdx = replacingIndex
                    if (targetIdx != null && targetIdx in screenshots.indices) {
                        val mutable = screenshots.toMutableList()
                        mutable[targetIdx] = attachment
                        screenshots = mutable
                    } else if (screenshots.size < BugReportAttachmentProcessor.MAX_ATTACHMENTS_PER_REPORT) {
                        screenshots = screenshots + attachment
                    }
                    replacingIndex = null
                }.onFailure { err ->
                    replacingIndex = null
                    attachmentError = err.message ?: "Failed to attach screenshot."
                }
            }
        } else {
            replacingIndex = null
        }
    }

    fun triggerSubmit() {
        if (isSubmitting) return
        val trimmedShort = shortDescription.trim()
        shortDescriptionError = trimmedShort.isEmpty()
        consentError = !consentConfirmed
        if (shortDescriptionError || consentError) return

        isSubmitting = true
        submissionErrorBanner = null

        coroutineScope.launch {
            val request = BugReportSubmissionRequest(
                category = selectedCategory,
                shortDescription = trimmedShort,
                detailedDescription = detailedDescription.trim(),
                screenshots = screenshots,
                diagnostics = diagnostics,
                userConsentConfirmed = consentConfirmed,
                idempotencyKey = pendingIdempotencyKey
            )
            val result = bugReportService.submitBugReport(request)
            isSubmitting = false
            result.onSuccess { res ->
                submittedResult = res
                submissionErrorBanner = null
                runCatching {
                    val repo = com.example.firebase.FirebaseAccountRepository(context)
                    val currentUser = repo.auth.currentUser
                    if (currentUser != null) {
                        repo.submitCloudBugReport(
                            com.example.firebase.CloudBugReportRecord(
                                reportId = res.reportId,
                                userId = currentUser.uid,
                                userEmail = currentUser.email,
                                category = selectedCategory.id,
                                shortDescription = trimmedShort,
                                detailedDescription = detailedDescription.trim().takeIf { it.isNotEmpty() },
                                status = "NEW",
                                appVersion = diagnostics.appVersion,
                                deviceInfo = diagnostics.deviceSummary,
                                screenshotCount = res.uploadedScreenshotCount,
                                createdAtMillis = System.currentTimeMillis(),
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }.onFailure {
                // Friendly user-facing error message while preserving all report contents and attachments for retry
                submissionErrorBanner = context.getString(R.string.bug_report_error_message)
                // Generate a fresh key only if the previous attempt was not stored
                pendingIdempotencyKey = UUID.randomUUID().toString()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.BugReport,
                            contentDescription = null,
                            tint = Color(0xFF0284C7),
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.report_a_bug_title),
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("bug_report_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .testTag("bug_report_screen"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Header Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF0284C7),
                                    Color(0xFF0369A1)
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.BugReport,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.bug_report_hero_title),
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = stringResource(R.string.bug_report_hero_desc),
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
            }

            if (submittedResult != null) {
                val success = submittedResult!!
                // Successful Submission Confirmation Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bug_report_success_card"),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                    border = BorderStroke(1.5.dp, Color(0xFF10B981))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFD1FAE5)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF059669),
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        Text(
                            text = stringResource(R.string.bug_report_success_title),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = Color(0xFF065F46)
                        )

                        Text(
                            text = stringResource(R.string.bug_report_success_message),
                            fontSize = 14.sp,
                            color = Color(0xFF047857),
                            lineHeight = 20.sp,
                            modifier = Modifier.testTag("bug_report_success_message_text")
                        )

                        // Render Report ID in LTR layout direction so it displays properly inside both RTL Arabic and LTR English
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFF6EE7B7))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.ConfirmationNumber,
                                        contentDescription = null,
                                        tint = Color(0xFF059669),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "${stringResource(R.string.bug_report_id_label)}: ${success.reportId}",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = Color(0xFF065F46),
                                        modifier = Modifier.testTag("bug_report_submitted_id_text")
                                    )
                                }
                            }
                        }

                        if (!success.attachmentWarning.isNullOrBlank()) {
                            Text(
                                text = success.attachmentWarning,
                                fontSize = 12.sp,
                                color = Color(0xFFB45309)
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = {
                                submittedResult = null
                                shortDescription = ""
                                detailedDescription = ""
                                screenshots = emptyList()
                                consentConfirmed = false
                                pendingIdempotencyKey = UUID.randomUUID().toString()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bug_report_reset_button")
                        ) {
                            Text(
                                text = stringResource(R.string.bug_report_submit_another_btn),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                // Failed Submission Friendly Error Banner (Preserves report contents for retry)
                if (submissionErrorBanner != null) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bug_report_submission_error_banner"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2)),
                        border = BorderStroke(1.dp, Color(0xFFF87171))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFDC2626)
                                )
                                Text(
                                    text = submissionErrorBanner!!,
                                    color = Color(0xFF991B1B),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Button(
                                onClick = { triggerSubmit() },
                                enabled = !isSubmitting,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bug_report_retry_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.bug_report_retry_btn), color = Color.White)
                            }
                        }
                    }
                }

                // A. Issue Category Selection Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bug_report_category_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bug_report_category_label),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BugReportCategory.entries.forEach { cat ->
                                val isSelected = selectedCategory == cat
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedCategory = cat },
                                    label = {
                                        Text(
                                            text = stringResource(cat.titleResId),
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else null,
                                    modifier = Modifier.testTag("bug_category_chip_${cat.id}")
                                )
                            }
                        }
                    }
                }

                // B & C. Short Description (Required) and Detailed Description (Optional)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bug_report_short_desc_label),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = shortDescription,
                            onValueChange = {
                                if (it.length <= BugReportService.MAX_SHORT_DESCRIPTION_LENGTH) {
                                    shortDescription = it
                                    if (it.isNotBlank()) shortDescriptionError = false
                                }
                            },
                            placeholder = { Text(stringResource(R.string.bug_report_short_desc_placeholder)) },
                            isError = shortDescriptionError,
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bug_report_short_description_input")
                        )
                        if (shortDescriptionError) {
                            Text(
                                text = stringResource(R.string.bug_report_short_desc_error),
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                modifier = Modifier.testTag("bug_report_short_description_error")
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = stringResource(R.string.bug_report_detailed_desc_label),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = detailedDescription,
                            onValueChange = {
                                if (it.length <= BugReportService.MAX_DETAILED_DESCRIPTION_LENGTH) {
                                    detailedDescription = it
                                }
                            },
                            placeholder = { Text(stringResource(R.string.bug_report_detailed_desc_placeholder)) },
                            minLines = 4,
                            maxLines = 7,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bug_report_detailed_description_input")
                        )
                    }
                }

                // D. Optional Screenshot Attachments Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bug_report_screenshots_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Outlined.AddPhotoAlternate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.bug_report_screenshots_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.bug_report_screenshots_desc),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (attachmentError != null) {
                            Text(
                                text = attachmentError!!,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                modifier = Modifier.testTag("bug_report_attachment_error")
                            )
                        }

                        screenshots.forEachIndexed { idx, item ->
                            val previewBitmap = remember(item.id, item.compressedBytes) {
                                try {
                                    BitmapFactory.decodeByteArray(item.compressedBytes, 0, item.compressedBytes.size)
                                        ?.asImageBitmap()
                                } catch (_: Exception) {
                                    null
                                }
                            }
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bug_report_screenshot_item_$idx"),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (previewBitmap != null) {
                                        Image(
                                            bitmap = previewBitmap,
                                            contentDescription = item.fileName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Outlined.Image,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.fileName,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "${item.width}x${item.height} • ${item.compressedSizeKb} KB",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    TextButton(
                                        onClick = {
                                            replacingIndex = idx
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier.testTag("bug_report_replace_screenshot_$idx")
                                    ) {
                                        Text(stringResource(R.string.bug_report_replace_screenshot_btn), fontSize = 12.sp)
                                    }

                                    IconButton(
                                        onClick = {
                                            screenshots = screenshots.filterIndexed { i, _ -> i != idx }
                                        },
                                        modifier = Modifier.testTag("bug_report_remove_screenshot_$idx")
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = stringResource(R.string.bug_report_remove_screenshot_btn),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }

                        if (screenshots.size < BugReportAttachmentProcessor.MAX_ATTACHMENTS_PER_REPORT) {
                            OutlinedButton(
                                onClick = {
                                    replacingIndex = null
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bug_report_add_screenshot_button")
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.bug_report_add_screenshot_btn))
                            }
                        }
                    }
                }

                // E. Automatic Technical Diagnostics Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bug_report_diagnostics_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF0F9FF)),
                    border = BorderStroke(1.dp, Color(0xFF7DD3FC))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Memory,
                                contentDescription = null,
                                tint = Color(0xFF0284C7),
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.bug_report_diagnostics_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color(0xFF0C4A6E)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.bug_report_diagnostics_desc),
                                    fontSize = 12.sp,
                                    color = Color(0xFF0369A1),
                                    lineHeight = 17.sp
                                )
                            }
                        }

                        TextButton(
                            onClick = { showDiagnosticsPreview = !showDiagnosticsPreview },
                            modifier = Modifier.testTag("bug_report_toggle_diagnostics_button")
                        ) {
                            Icon(
                                imageVector = if (showDiagnosticsPreview) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = Color(0xFF0284C7)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (showDiagnosticsPreview) {
                                    stringResource(R.string.bug_report_hide_diagnostics_btn)
                                } else {
                                    stringResource(R.string.bug_report_view_diagnostics_btn)
                                },
                                color = Color(0xFF0284C7),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }

                        AnimatedVisibility(visible = showDiagnosticsPreview) {
                            // Render technical diagnostic metrics in LTR so device/version/package strings never jumble in RTL
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Surface(
                                    color = Color.White,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bug_report_diagnostics_preview_box")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        DiagnosticMetricRow("App", "${diagnostics.appName} v${diagnostics.appVersion} (${diagnostics.buildNumber})")
                                        DiagnosticMetricRow("Package", diagnostics.packageId)
                                        DiagnosticMetricRow("Device", diagnostics.deviceSummary)
                                        DiagnosticMetricRow("OS", diagnostics.osVersion)
                                        DiagnosticMetricRow("Resolution", diagnostics.screenResolution)
                                        diagnostics.availableStorage?.let { DiagnosticMetricRow("Storage", it) }
                                        DiagnosticMetricRow("Language", diagnostics.language)
                                        DiagnosticMetricRow("Theme", diagnostics.selectedTheme)
                                        diagnostics.currentScreen?.let { DiagnosticMetricRow("Screen", it) }
                                        diagnostics.sessionDurationFormatted?.let { DiagnosticMetricRow("Uptime", it) }
                                        DiagnosticMetricRow("Recent Errors", "${diagnostics.recentLogs.size} sanitized entries")
                                    }
                                }
                            }
                        }
                    }
                }

                // F. Explicit User Consent & Submit Button
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (consentError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    consentConfirmed = !consentConfirmed
                                    if (consentConfirmed) consentError = false
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = consentConfirmed,
                                onCheckedChange = {
                                    consentConfirmed = it
                                    if (it) consentError = false
                                },
                                modifier = Modifier.testTag("bug_report_consent_checkbox")
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.bug_report_consent_notice),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 18.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (consentError) {
                            Text(
                                text = stringResource(R.string.bug_report_consent_required_error),
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                modifier = Modifier.testTag("bug_report_consent_error")
                            )
                        }
                    }
                }

                Button(
                    onClick = { triggerSubmit() },
                    enabled = !isSubmitting,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0284C7),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("bug_report_submit_button")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(22.dp)
                                .testTag("bug_report_submitting_indicator"),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.bug_report_submitting_btn),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.bug_report_submit_btn),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DiagnosticMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "$label:",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF0369A1)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = Color(0xFF0C4A6E)
        )
    }
}
