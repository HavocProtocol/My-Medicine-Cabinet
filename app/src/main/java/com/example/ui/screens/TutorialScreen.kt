package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.tutorial.TutorialActionShortcut
import com.example.ui.tutorial.TutorialCallout
import com.example.ui.tutorial.TutorialCalloutType
import com.example.ui.tutorial.TutorialContentCatalog
import com.example.ui.tutorial.TutorialFaqItem
import com.example.ui.tutorial.TutorialSectionModel
import com.example.ui.tutorial.TutorialStepItem
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TutorialScreen(
    onBack: () -> Unit,
    onNavigateToRoute: (String) -> Unit = {},
    forceArabic: Boolean? = null,
    forceLanguageCode: String? = null
) {
    val context = LocalContext.current
    val activeLangCode = when {
        !forceLanguageCode.isNullOrBlank() -> forceLanguageCode
        forceArabic == true -> "ar"
        forceArabic == false -> "en"
        else -> TutorialContentCatalog.getActiveLanguageCode(context)
    }
    val isArabic = activeLangCode.startsWith("ar")
    val isForcedArabic = forceArabic == true || forceLanguageCode == "ar"
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    val allSections = remember(activeLangCode) {
        TutorialContentCatalog.getSections(
            context = context,
            forceArabic = forceArabic,
            forceLanguageCode = activeLangCode
        )
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var expandedSectionIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    var exploredSectionIds by remember {
        mutableStateOf(TutorialContentCatalog.getExploredSectionIds(context))
    }

    val filteredSections = remember(allSections, searchQuery) {
        if (searchQuery.isBlank()) {
            allSections
        } else {
            allSections.filter { it.matchesSearch(searchQuery) }
        }
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val screenTitle = if (isForcedArabic) "كيفية استخدام التطبيق" else stringResource(R.string.tutorial_title)
    val welcomeHeadline = if (isForcedArabic) {
        "تعرّف على كيفية الاستفادة من جميع مميزات دوائي المنزلي."
    } else {
        stringResource(R.string.tutorial_welcome_headline)
    }
    val welcomeSubheadline = if (isForcedArabic) {
        "اضغط على أي قسم أدناه لاستكشاف الشرح التفصيلي خطوة بخطوة، والنصائح العملية، والاختصارات المباشرة."
    } else {
        stringResource(R.string.tutorial_welcome_subheadline)
    }
    val searchPlaceholder = if (isForcedArabic) {
        "ابحث في الدليل أو المميزات أو الأسئلة..."
    } else {
        stringResource(R.string.tutorial_search_placeholder)
    }
    val clearSearchLabel = if (isForcedArabic) "مسح البحث" else stringResource(R.string.tutorial_search_clear)
    val expandAllLabel = if (isForcedArabic) "توسيع الكل" else stringResource(R.string.tutorial_expand_all)
    val collapseAllLabel = if (isForcedArabic) "طي الكل" else stringResource(R.string.tutorial_collapse_all)
    val progressText = if (isForcedArabic) {
        "تم استكشاف ${exploredSectionIds.size} من أصل ${allSections.size} قسماً"
    } else {
        stringResource(R.string.tutorial_progress_label, exploredSectionIds.size, allSections.size)
    }

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("tutorial_screen"),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Text(
                            text = screenTitle,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("tutorial_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    },
                    actions = {
                        val allExpanded = filteredSections.isNotEmpty() &&
                            filteredSections.all { expandedSectionIds.contains(it.id) }
                        TextButton(
                            onClick = {
                                if (allExpanded) {
                                    expandedSectionIds = emptyList()
                                } else {
                                    val allIds = filteredSections.map { it.id }
                                    expandedSectionIds = (expandedSectionIds + allIds).distinct()
                                    allIds.forEach { id ->
                                        exploredSectionIds = TutorialContentCatalog.markSectionExplored(context, id)
                                    }
                                }
                            },
                            modifier = Modifier.testTag(
                                if (allExpanded) "tutorial_collapse_all_button" else "tutorial_expand_all_button"
                            )
                        ) {
                            Icon(
                                imageVector = if (allExpanded) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (allExpanded) collapseAllLabel else expandAllLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("tutorial_sections_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Welcome Banner & Progress Indicator
                item(key = "welcome_header") {
                    TutorialWelcomeCard(
                        headline = welcomeHeadline,
                        subheadline = welcomeSubheadline,
                        progressText = progressText,
                        exploredCount = exploredSectionIds.size,
                        totalCount = allSections.size
                    )
                }

                // 2. Search Bar
                item(key = "search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { query ->
                            searchQuery = query
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tutorial_search_input"),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = searchPlaceholder,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("tutorial_search_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = clearSearchLabel
                                    )
                                }
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )
                }

                // 3. Empty Search State or Expandable Category Cards
                if (filteredSections.isEmpty()) {
                    item(key = "empty_search_state") {
                        TutorialEmptySearchState(
                            isArabic = isForcedArabic,
                            onResetSearch = { searchQuery = "" }
                        )
                    }
                } else {
                    items(
                        items = filteredSections,
                        key = { it.id }
                    ) { section ->
                        val isExpanded = expandedSectionIds.contains(section.id) ||
                            searchQuery.isNotBlank()
                        val isExplored = exploredSectionIds.contains(section.id)

                        ExpandableTutorialSectionCard(
                            section = section,
                            allSections = allSections,
                            isArabic = isForcedArabic,
                            isExpanded = isExpanded,
                            isExplored = isExplored,
                            onToggleExpand = {
                                val currentlyExpanded = expandedSectionIds.contains(section.id)
                                expandedSectionIds = if (currentlyExpanded) {
                                    expandedSectionIds - section.id
                                } else {
                                    exploredSectionIds = TutorialContentCatalog.markSectionExplored(
                                        context,
                                        section.id
                                    )
                                    expandedSectionIds + section.id
                                }
                            },
                            onActionShortcutClick = { destinationRoute ->
                                onNavigateToRoute(destinationRoute)
                            },
                            onRelatedSectionClick = { relatedId ->
                                if (!expandedSectionIds.contains(relatedId)) {
                                    expandedSectionIds = expandedSectionIds + relatedId
                                }
                                exploredSectionIds = TutorialContentCatalog.markSectionExplored(
                                    context,
                                    relatedId
                                )
                                val targetIndex = filteredSections.indexOfFirst { it.id == relatedId }
                                if (targetIndex >= 0) {
                                    coroutineScope.launch {
                                        // +2 accounts for welcome_header and search_bar items
                                        listState.animateScrollToItem(targetIndex + 2)
                                    }
                                }
                            }
                        )
                    }
                }

                // 4. Bottom completion button
                item(key = "footer_button") {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        shape = RoundedCornerShape(14.dp),
                        onClick = onBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("tutorial_done_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = if (isForcedArabic) "فهمت ذلك!" else stringResource(R.string.got_it),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun TutorialWelcomeCard(
    headline: String,
    subheadline: String,
    progressText: String,
    exploredCount: Int,
    totalCount: Int
) {
    val progressFraction = if (totalCount > 0) {
        (exploredCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tutorial_welcome_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = subheadline,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = progressText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("tutorial_progress_text")
                )
                Text(
                    text = "${(progressFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
private fun ExpandableTutorialSectionCard(
    section: TutorialSectionModel,
    allSections: List<TutorialSectionModel>,
    isArabic: Boolean,
    isExpanded: Boolean,
    isExplored: Boolean,
    onToggleExpand: () -> Unit,
    onActionShortcutClick: (String) -> Unit,
    onRelatedSectionClick: (String) -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "chevronRotation"
    )

    val containerColor = if (isExpanded) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }

    val borderStroke = if (isExpanded) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }

    val badgeLabel = if (isArabic) {
        "${section.topicCount} مواضيع"
    } else {
        stringResource(R.string.tutorial_topics_count, section.topicCount)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tutorial_section_card_${section.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = borderStroke,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isExpanded) 2.dp else 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Card Header (Clickable to expand/collapse)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClick = onToggleExpand
                    )
                    .padding(16.dp)
                    .testTag("tutorial_section_header_${section.id}")
                    .semantics {
                        contentDescription = section.title
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            if (isExpanded) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                            },
                            RoundedCornerShape(14.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = section.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isExplored) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = section.shortDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (isExpanded) 4 else 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) {
                        if (isArabic) "طي القسم" else "Collapse section"
                    } else {
                        if (isArabic) "توسيع القسم" else "Expand section"
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .rotate(chevronRotation)
                )
            }

            // Expandable Body
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(animationSpec = tween(durationMillis = 220)) +
                    fadeIn(animationSpec = tween(durationMillis = 180)),
                exit = shrinkVertically(animationSpec = tween(durationMillis = 200)) +
                    fadeOut(animationSpec = tween(durationMillis = 150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 18.dp)
                        .testTag("tutorial_section_body_${section.id}"),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    // 1. Section Introduction
                    Text(
                        text = section.introduction,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 21.sp
                    )

                    // 2. Visual Workflow Diagram
                    if (section.visualWorkflowSteps.isNotEmpty()) {
                        TutorialWorkflowRow(
                            workflowSteps = section.visualWorkflowSteps,
                            isArabic = isArabic
                        )
                    }

                    // 3. Numbered Step-by-Step Instructions
                    if (section.steps.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            section.steps.forEach { step ->
                                TutorialStepRow(step = step)
                            }
                        }
                    }

                    // 4. FAQ Items (for Troubleshooting & FAQ section)
                    if (section.faqItems.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            section.faqItems.forEach { faq ->
                                TutorialFaqCard(
                                    faq = faq,
                                    onActionClick = onActionShortcutClick
                                )
                            }
                        }
                    }

                    // 5. Helpful Tips
                    section.tips.forEach { tip ->
                        TutorialCalloutBox(
                            callout = tip,
                            defaultLabel = if (isArabic) "نصيحة مفيدة" else stringResource(R.string.tutorial_tips_heading)
                        )
                    }

                    // 6. Important Notes / Warnings
                    section.importantNotes.forEach { note ->
                        TutorialCalloutBox(
                            callout = note,
                            defaultLabel = if (isArabic) "ملاحظة هامة" else stringResource(R.string.tutorial_notes_heading)
                        )
                    }

                    // 7. Interactive Navigation Shortcuts ("Try It Now")
                    if (section.actionShortcuts.isNotEmpty()) {
                        TutorialActionShortcutsSection(
                            shortcuts = section.actionShortcuts,
                            isArabic = isArabic,
                            onShortcutClick = onActionShortcutClick
                        )
                    }

                    // 8. Related Sections Chips
                    if (section.relatedSectionIds.isNotEmpty()) {
                        val relatedModels = section.relatedSectionIds.mapNotNull { id ->
                            allSections.find { it.id == id }
                        }
                        if (relatedModels.isNotEmpty()) {
                            TutorialRelatedSectionsRow(
                                parentSectionId = section.id,
                                relatedSections = relatedModels,
                                isArabic = isArabic,
                                onRelatedClick = onRelatedSectionClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TutorialWorkflowRow(
    workflowSteps: List<String>,
    isArabic: Boolean
) {
    val workflowTitle = if (isArabic) "نظرة عامة على المسار" else stringResource(R.string.tutorial_workflow_heading)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Text(
                text = workflowTitle,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                workflowSteps.forEachIndexed { index, label ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    if (index < workflowSteps.lastIndex) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TutorialStepRow(step: TutorialStepItem) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = step.stepNumber.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = step.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp
                )
            }
        }
    }
}

@Composable
private fun TutorialFaqCard(
    faq: TutorialFaqItem,
    onActionClick: (String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tutorial_faq_card_${faq.id}"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = faq.question,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = faq.answer,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp
            )
            if (faq.actionDestination != null && !faq.actionLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onActionClick(faq.actionDestination.route) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("tutorial_faq_action_${faq.id}"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = faq.actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun TutorialCalloutBox(
    callout: TutorialCallout,
    defaultLabel: String
) {
    val isTip = callout.type == TutorialCalloutType.TIP
    val containerColor = if (isTip) {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    }
    val accentColor = if (isTip) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.error
    }
    val contentColor = if (isTip) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (isTip) Icons.Default.Lightbulb else Icons.Default.WarningAmber,
                contentDescription = defaultLabel,
                tint = accentColor,
                modifier = Modifier
                    .size(22.dp)
                    .padding(top = 2.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = callout.title.ifBlank { defaultLabel },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = callout.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.9f),
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun TutorialActionShortcutsSection(
    shortcuts: List<TutorialActionShortcut>,
    isArabic: Boolean,
    onShortcutClick: (String) -> Unit
) {
    val tryItLabel = if (isArabic) "جرّب الميزة الآن" else stringResource(R.string.tutorial_quick_actions_heading)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = tryItLabel,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        shortcuts.forEach { shortcut ->
            FilledTonalButton(
                onClick = { onShortcutClick(shortcut.destination.route) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("tutorial_action_${shortcut.id}"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Icon(
                    imageVector = shortcut.icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = shortcut.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Start
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TutorialRelatedSectionsRow(
    parentSectionId: String,
    relatedSections: List<TutorialSectionModel>,
    isArabic: Boolean,
    onRelatedClick: (String) -> Unit
) {
    val relatedHeader = if (isArabic) "أقسام ذات صلة" else stringResource(R.string.tutorial_related_heading)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = relatedHeader,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            relatedSections.forEach { related ->
                AssistChip(
                    onClick = { onRelatedClick(related.id) },
                    modifier = Modifier.testTag("tutorial_related_chip_${parentSectionId}_${related.id}"),
                    label = {
                        Text(
                            text = related.title,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = related.icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun TutorialEmptySearchState(
    isArabic: Boolean,
    onResetSearch: () -> Unit
) {
    val emptyTitle = if (isArabic) {
        "لا توجد أقسام مطابقة"
    } else {
        stringResource(R.string.tutorial_empty_search_title)
    }
    val emptySubtitle = if (isArabic) {
        "لم نجد أي موضوع يطابق بحثك. جرّب كلمات مفتاحية أخرى مثل «صلاحية» أو «تذكير» أو «ماسح» أو «تعبئة»."
    } else {
        stringResource(R.string.tutorial_empty_search_desc)
    }
    val resetLabel = if (isArabic) {
        "عرض جميع أقسام الدليل"
    } else {
        stringResource(R.string.tutorial_reset_search_btn)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("tutorial_empty_search_state"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.SearchOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = emptyTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = emptySubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(
                onClick = onResetSearch,
                modifier = Modifier.testTag("tutorial_reset_search_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = resetLabel,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
