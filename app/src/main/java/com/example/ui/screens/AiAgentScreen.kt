package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.ContactsContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.AiSelectedContact
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.theme.LocalDragonColors
import com.example.ui.viewmodel.AiChatMessage
import com.example.ui.viewmodel.AiUiState
import com.example.util.BengaliFormat
import com.example.util.ContactHelper
import com.example.util.LocalAppStrings

@Composable
fun AiAgentScreen(
    messages: List<AiChatMessage>,
    aiUiState: AiUiState,
    selectedContact: AiSelectedContact? = null,
    onSelectContact: (AiSelectedContact?) -> Unit = {},
    onBack: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onClearChat: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var showEditContactAddressDialog by remember { mutableStateOf(false) }
    var showFallbackDirectoryDialog by remember { mutableStateOf(false) }

    val latestSelectContact by rememberUpdatedState(onSelectContact)

    val aiContactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            val info = ContactHelper.extractRichContactFromUri(context, uri)
            if (info != null) {
                val picked = AiSelectedContact(
                    name = info.name,
                    phone = info.phone,
                    address = info.companyOrAddress
                )
                latestSelectContact(picked)
                val msg = if (s.isEn) {
                    "Contact selected: ${picked.name}" +
                        if (picked.address.isNotBlank()) " • Address: ${picked.address}" else ""
                } else {
                    "কন্টাক্ট যুক্ত হয়েছে: ${picked.name}" +
                        if (picked.address.isNotBlank()) " • ঠিকানা: ${picked.address}" else ""
                }
                onShowMessage(msg)
            } else {
                showFallbackDirectoryDialog = true
            }
        }
    }

    val launchPhoneBookPicker = {
        val intent = Intent(
            Intent.ACTION_PICK,
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        )
        try {
            aiContactPickerLauncher.launch(intent)
        } catch (_: Exception) {
            showFallbackDirectoryDialog = true
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Launch phonebook picker regardless — READ_CONTACTS lets us also read Company name as address,
        // while ACTION_PICK still returns Name & Phone even if permission wasn't granted.
        launchPhoneBookPicker()
    }

    val quickPrompts = remember(s.isEn) {
        if (s.isEn) {
            listOf(
                "How much total customer due is pending?",
                "Record 500 taka payment from ...",
                "Place an order for ...",
                "Which products have low stock?"
            )
        } else {
            listOf(
                "মোট বাকি কত টাকা পাওনা আছে?",
                "কার কার কাছে বেশি বাকি আছে?",
                "কোন কোন পণ্যের স্টক কম আছে?",
                "আজকের মোট বিক্রি ও আদায় কত?"
            )
        }
    }

    val latestSubmit by rememberUpdatedState(onSubmitCommand)

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
    }

    DisposableEffect(speechRecognizer) {
        if (speechRecognizer != null) {
            speechRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    isListening = false
                }

                override fun onError(error: Int) {
                    isListening = false
                    val msg = if (s.isEn) "Voice recognition did not catch anything. Please try again."
                    else "ভয়েস বুঝতে সমস্যা হয়েছে, অনুগ্রহ করে আবার চেষ্টা করুন।"
                    onShowMessage(msg)
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (spoken.isNotBlank()) {
                        inputText = ""
                        latestSubmit(spoken)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                    if (!partial.isNullOrBlank()) {
                        inputText = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        onDispose {
            runCatching { speechRecognizer?.destroy() }
        }
    }

    val voiceActivityFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotBlank()) {
            inputText = ""
            latestSubmit(spoken)
        }
    }

    fun startVoiceListening() {
        val localeTag = if (s.isEn) "en-US" else "bn-BD"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        if (speechRecognizer != null) {
            try {
                isListening = true
                speechRecognizer.startListening(intent)
                return
            } catch (_: Exception) {
                isListening = false
            }
        }
        try {
            voiceActivityFallbackLauncher.launch(intent)
        } catch (_: Exception) {
            onShowMessage(
                if (s.isEn) "Voice input is not supported on this device."
                else "এই ডিভাইসে ভয়েস ইনপুট সাপোর্ট পাওয়া যায়নি।"
            )
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceListening()
        } else {
            onShowMessage(
                if (s.isEn) "Microphone permission is required for voice commands."
                else "ভয়েস কমান্ডের জন্য মাইক্রোফোন অনুমতি প্রয়োজন।"
            )
        }
    }

    LaunchedEffect(messages.size, aiUiState) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            DragonSubTopBar(
                title = s.aiTitle,
                subtitle = s.aiSubtitle,
                onBack = onBack,
                actions = {
                    if (messages.isNotEmpty()) {
                        IconButton(
                            onClick = onClearChat,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_clear_btn")
                        ) {
                            Icon(
                                Icons.Filled.DeleteSweep,
                                contentDescription = s.aiClearChat,
                                tint = Color.White
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "ai_welcome_card") {
                    DragonCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = s.aiTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = s.aiWelcome,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (s.isEn) {
                                    "Example: \"Karim paid 500 taka\" • \"Order 10 cushions for Gazi Bedding\""
                                } else {
                                    "উদাহরণ: \"করিম ৫০০ টাকা জমা দিয়েছে\" • \"গাজী বেডিং ১০টা কুশন অর্ডার করো\""
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.mutedText
                            )
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    AiMessageBubble(msg = msg)
                }

                if (aiUiState is AiUiState.Loading) {
                    item(key = "ai_loading") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, ext.cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = if (s.isEn) "Thinking & updating..." else "হিসাব যাচাই ও সম্পন্ন হচ্ছে...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Selected Phonebook Contact Preview Banner
            if (selectedContact != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("ai_selected_contact_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Outlined.Contacts,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = selectedContact.name.ifBlank { if (s.isEn) "Contact" else "কন্টাক্ট" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (selectedContact.phone.isNotBlank()) {
                                    Text(
                                        text = "• ${BengaliFormat.toEnglishDigits(selectedContact.phone)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.mutedText,
                                        maxLines = 1
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.clickable { showEditContactAddressDialog = true }
                            ) {
                                Icon(
                                    Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (selectedContact.address.isNotBlank()) {
                                        if (s.isEn) "Address: ${selectedContact.address}"
                                        else "ঠিকানা: ${selectedContact.address}"
                                    } else {
                                        if (s.isEn) "No company address (tap to add)"
                                        else "কোম্পানি ঠিকানা নেই (লিখতে ট্যাপ করুন)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selectedContact.address.isNotBlank()) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        ext.mutedText
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = if (s.isEn) "Edit Address" else "ঠিকানা সম্পাদনা",
                                    tint = ext.mutedText,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onSelectContact(null) },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("ai_clear_contact_btn")
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = if (s.isEn) "Remove Contact" else "কন্টাক্ট সরান",
                                tint = ext.danger,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Quick Prompt Chips
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(quickPrompts) { chipText ->
                    SuggestionChip(
                        onClick = {
                            if (chipText.endsWith("...")) {
                                inputText = chipText.removeSuffix("...")
                            } else {
                                onSubmitCommand(chipText)
                            }
                        },
                        label = { Text(chipText, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            // Input + Voice + Contact Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            val hasContactsPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.READ_CONTACTS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasContactsPerm) {
                                launchPhoneBookPicker()
                            } else {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (selectedContact != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            contentColor = if (selectedContact != null) {
                                Color.White
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        ),
                        modifier = Modifier
                            .size(46.dp)
                            .testTag("ai_add_contact_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = if (s.isEn) "Add Contact from Phonebook" else "ফোনবুক থেকে কন্টাক্ট যোগ করুন"
                        )
                    }

                    FilledTonalIconButton(
                        onClick = {
                            if (isListening) {
                                runCatching { speechRecognizer?.stopListening() }
                                isListening = false
                            } else {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    startVoiceListening()
                                } else {
                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (isListening) ext.danger else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (isListening) Color.White else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .size(46.dp)
                            .testTag("ai_mic_button")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                            contentDescription = s.aiMicDesc
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isListening) {
                                    Icon(
                                        Icons.Filled.GraphicEq,
                                        contentDescription = null,
                                        tint = ext.danger,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    text = when {
                                        isListening -> s.aiListeningHint
                                        selectedContact != null -> if (s.isEn) {
                                            "Order items for ${selectedContact.name}..."
                                        } else {
                                            "${selectedContact.name}-এর অর্ডার লিখুন বা বলুন..."
                                        }
                                        else -> s.aiInputHint
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        maxLines = 3,
                        shape = RoundedCornerShape(18.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank() && aiUiState !is AiUiState.Loading) {
                                    val prompt = inputText
                                    inputText = ""
                                    onSubmitCommand(prompt)
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_text_input")
                    )

                    IconButton(
                        onClick = {
                            if (inputText.isNotBlank() && aiUiState !is AiUiState.Loading) {
                                val prompt = inputText
                                inputText = ""
                                onSubmitCommand(prompt)
                            }
                        },
                        enabled = inputText.isNotBlank() && aiUiState !is AiUiState.Loading,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(
                                if (inputText.isNotBlank() && aiUiState !is AiUiState.Loading) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    ext.subtleSurface
                                }
                            )
                            .testTag("ai_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = s.aiSendDesc,
                            tint = if (inputText.isNotBlank() && aiUiState !is AiUiState.Loading) {
                                Color.White
                            } else {
                                ext.mutedText
                            }
                        )
                    }
                }
            }
        }
    }

    if (showEditContactAddressDialog && selectedContact != null) {
        var addrInput by remember(selectedContact) { mutableStateOf(selectedContact.address) }
        AlertDialog(
            onDismissRequest = { showEditContactAddressDialog = false },
            title = { Text(if (s.isEn) "Delivery Address" else "ডেলিভারি ঠিকানা") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${selectedContact.name} (${BengaliFormat.toEnglishDigits(selectedContact.phone)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.mutedText
                    )
                    OutlinedTextField(
                        value = addrInput,
                        onValueChange = { addrInput = it },
                        label = { Text(if (s.isEn) "Company / Address" else "কোম্পানি / ঠিকানা") },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSelectContact(selectedContact.copy(address = addrInput.trim()))
                    showEditContactAddressDialog = false
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showEditContactAddressDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (showFallbackDirectoryDialog) {
        AlertDialog(
            onDismissRequest = { showFallbackDirectoryDialog = false },
            title = { Text(if (s.isEn) "Select Contact" else "কন্টাক্ট ডিরেক্টরি") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(ContactHelper.fallbackDirectory) { fc ->
                        DragonCard(
                            onClick = {
                                onSelectContact(
                                    AiSelectedContact(
                                        name = fc.name,
                                        phone = fc.phone,
                                        address = fc.address
                                    )
                                )
                                showFallbackDirectoryDialog = false
                            }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(fc.name, fontWeight = FontWeight.Bold)
                                Text(
                                    "${fc.phone} • ${fc.address}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFallbackDirectoryDialog = false }) { Text(s.close) }
            }
        )
    }
}

@Composable
private fun AiMessageBubble(msg: AiChatMessage) {
    val ext = LocalDragonColors.current
    val align = if (msg.isUser) Alignment.End else Alignment.Start
    val bgColor = when {
        msg.isError -> ext.dangerBg
        msg.isUser -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surface
    }
    val textColor = when {
        msg.isError -> ext.danger
        msg.isUser -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val border = if (msg.isUser) null else BorderStroke(1.dp, if (msg.isError) ext.danger.copy(alpha = 0.4f) else ext.cardBorder)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = align
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (msg.isUser) 16.dp else 4.dp,
                bottomEnd = if (msg.isUser) 4.dp else 16.dp
            ),
            color = bgColor,
            border = border,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!msg.actionSummary.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ext.successBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = ext.success,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = msg.actionSummary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ext.success
                            )
                        }
                    }
                }
                if (msg.isError) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = ext.danger,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor
                        )
                    }
                } else {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor
                    )
                }
                Text(
                    text = BengaliFormat.formatTime(msg.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (msg.isUser) Color.White.copy(alpha = 0.78f) else ext.mutedText
                )
            }
        }
    }
}
