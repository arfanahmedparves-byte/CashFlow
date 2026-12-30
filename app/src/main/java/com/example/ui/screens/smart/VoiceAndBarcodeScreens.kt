package com.example.ui.screens.smart

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.CustomerEntity
import com.example.data.local.LedgerType
import com.example.data.local.ProductEntity
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.ParsedVoiceEntry
import com.example.util.VoiceCommandParser
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

// ==================== 1. Voice Ledger Entry Screen ====================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceEntryScreen(
    customers: List<CustomerEntity>,
    onBack: () -> Unit,
    onSaveEntry: (customerId: Long, type: LedgerType, amount: Double, note: String) -> Unit,
    onCreateCustomerAndSave: (name: String, type: LedgerType, amount: Double, note: String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    var spokenText by remember { mutableStateOf("") }
    var parsed by remember { mutableStateOf<ParsedVoiceEntry?>(null) }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var customerExpanded by remember { mutableStateOf(false) }
    var amountTxt by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(LedgerType.PAYMENT) }
    var newNameTxt by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val matches = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val best = matches?.firstOrNull().orEmpty()
            if (best.isNotBlank()) {
                spokenText = best
                val p = VoiceCommandParser.parse(best, customers)
                parsed = p
                selectedCustomer = p.matchedCustomer
                newNameTxt = p.guessedName
                amountTxt = if (p.amount > 0) p.amount.toLong().toString() else ""
                selectedType = p.ledgerType
                errorMsg = null
            }
        }
    }

    val startSpeech: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "বলুন যেমন: রহিম ৫০০ টাকা জমা")
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: Exception) {
            errorMsg = "আপনার ফোনে ভয়েস রিকগনিশন সেবা পাওয়া যায়নি।"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startSpeech() else errorMsg = "মাইক্রোফোন অনুমতি না দেওয়ায় ভয়েস এন্ট্রি চালু করা যায়নি।"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "ভয়েস হিসাব এন্ট্রি",
            subtitle = "মুখে বলুন, সাথে সাথে খাতায় যোগ হবে",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FilledIconButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) startSpeech() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .size(82.dp)
                                .testTag("voice_mic_btn")
                        ) {
                            Icon(
                                Icons.Filled.Mic,
                                contentDescription = "মুখে বলুন",
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        Text(
                            "মাইকে চাপ দিয়ে বলুন",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "উদাহরণ: “রহিম ৫০০ টাকা জমা” বা “করিম ১২০০ বাকি”",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText
                        )
                        if (errorMsg != null) {
                            Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = ext.danger)
                        }
                    }
                }
            }

            if (spokenText.isNotBlank()) {
                item {
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("আপনি বলেছেন:", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                            Text("“$spokenText”", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = selectedType == LedgerType.PAYMENT,
                                    onClick = { selectedType = LedgerType.PAYMENT },
                                    label = { Text("জমা / আদায়") }
                                )
                                FilterChip(
                                    selected = selectedType == LedgerType.SALE,
                                    onClick = { selectedType = LedgerType.SALE },
                                    label = { Text("বাকি / বিক্রি") }
                                )
                            }

                            if (customers.isNotEmpty()) {
                                ExposedDropdownMenuBox(expanded = customerExpanded, onExpandedChange = { customerExpanded = it }) {
                                    OutlinedTextField(
                                        value = selectedCustomer?.name ?: "নতুন কাস্টমার হিসেবে যোগ করুন",
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("কাস্টমার নির্বাচন") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(customerExpanded) },
                                        modifier = Modifier.menuAnchor().fillMaxWidth()
                                    )
                                    ExposedDropdownMenu(expanded = customerExpanded, onDismissRequest = { customerExpanded = false }) {
                                        DropdownMenuItem(
                                            text = { Text("নতুন কাস্টমার হিসেবে যোগ করুন") },
                                            onClick = { selectedCustomer = null; customerExpanded = false }
                                        )
                                        customers.forEach { c ->
                                            DropdownMenuItem(
                                                text = { Text("${c.name} (${c.phone})") },
                                                onClick = { selectedCustomer = c; customerExpanded = false }
                                            )
                                        }
                                    }
                                }
                            }

                            if (selectedCustomer == null) {
                                OutlinedTextField(
                                    value = newNameTxt,
                                    onValueChange = { newNameTxt = it },
                                    label = { Text("নতুন কাস্টমারের নাম") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            OutlinedTextField(
                                value = amountTxt,
                                onValueChange = { amountTxt = it },
                                label = { Text("টাকার পরিমাণ") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    val amt = BengaliFormat.parseAmount(amountTxt)
                                    if (amt <= 0.0) {
                                        errorMsg = "সঠিক টাকার পরিমাণ লিখুন।"
                                        return@Button
                                    }
                                    val note = parsed?.note ?: "ভয়েস এন্ট্রি: $spokenText"
                                    val cust = selectedCustomer
                                    if (cust != null) {
                                        onSaveEntry(cust.id, selectedType, amt, note)
                                        spokenText = ""
                                        parsed = null
                                    } else if (newNameTxt.isNotBlank()) {
                                        onCreateCustomerAndSave(newNameTxt.trim(), selectedType, amt, note)
                                        spokenText = ""
                                        parsed = null
                                    } else {
                                        errorMsg = "কাস্টমারের নাম দিন।"
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("খাতায় সংরক্ষণ করুন")
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== 2. Barcode / QR Scanner Screen ====================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarcodeScannerScreen(
    products: List<ProductEntity>,
    onBack: () -> Unit,
    onQuickAddStock: (ProductEntity, Double) -> Unit,
    onAssignBarcode: (ProductEntity, String) -> Unit,
    onOpenPos: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ext = LocalDragonColors.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    var scannedCode by remember { mutableStateOf("") }
    var showAssignDialog by remember { mutableStateOf(false) }

    val matchedProduct = remember(scannedCode, products) {
        if (scannedCode.isBlank()) null
        else products.firstOrNull { it.barcode.equals(scannedCode.trim(), ignoreCase = true) }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "বারকোড / QR স্ক্যানার",
            subtitle = "পণ্য স্ক্যান করে দ্রুত স্টক বা বিক্রি করুন",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                if (!hasCameraPermission) {
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(42.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("বারকোড স্ক্যান করতে ক্যামেরার অনুমতি প্রয়োজন", fontWeight = FontWeight.Bold)
                            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                Text("ক্যামেরা অনুমতি দিন")
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(16.dp))
                    ) {
                        val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
                        val scanner = remember { BarcodeScanning.getClient() }
                        val pauseAnalysis by rememberUpdatedState(scannedCode.isNotBlank() || showAssignDialog)
                        val lastAnalyzedAt = remember { java.util.concurrent.atomic.AtomicLong(0L) }
                        var boundCameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
                        DisposableEffect(Unit) {
                            onDispose {
                                runCatching { boundCameraProvider?.unbindAll() }
                                boundCameraProvider = null
                                scanner.close()
                                cameraExecutor.shutdown()
                            }
                        }
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    val cameraProvider = cameraProviderFuture.get()
                                    boundCameraProvider = cameraProvider
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (pauseAnalysis || now - lastAnalyzedAt.get() < 350L) {
                                            imageProxy.close()
                                            return@setAnalyzer
                                        }
                                        val mediaImage = imageProxy.image
                                        if (mediaImage != null) {
                                            lastAnalyzedAt.set(now)
                                            val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                                            scanner.process(img)
                                                .addOnSuccessListener { barcodes ->
                                                    val code = barcodes.firstOrNull()?.rawValue
                                                    if (!code.isNullOrBlank()) {
                                                        scannedCode = code
                                                    }
                                                }
                                                .addOnCompleteListener { imageProxy.close() }
                                        } else {
                                            imageProxy.close()
                                        }
                                    }
                                    runCatching {
                                        cameraProvider.unbindAll()
                                        cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            analysis
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = scannedCode,
                    onValueChange = { scannedCode = it },
                    label = { Text("স্ক্যান করা / ম্যানুয়াল বারকোড") },
                    trailingIcon = {
                        if (scannedCode.isNotBlank()) {
                            IconButton(onClick = { scannedCode = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = "মুছুন")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("barcode_input_field")
                )
            }

            if (scannedCode.isNotBlank()) {
                item {
                    if (matchedProduct != null) {
                        DragonCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("পণ্য পাওয়া গেছে!", style = MaterialTheme.typography.labelSmall, color = ext.success, fontWeight = FontWeight.Bold)
                                Text(matchedProduct.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "দাম: ${BengaliFormat.formatTaka(matchedProduct.sellingPrice)}  •  বর্তমান স্টক: ${BengaliFormat.formatNumber(matchedProduct.stock)} ${matchedProduct.stockUnit}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onQuickAddStock(matchedProduct, 1.0) }, modifier = Modifier.weight(1f)) {
                                        Text("+১ স্টক যোগ")
                                    }
                                    OutlinedButton(onClick = onOpenPos, modifier = Modifier.weight(1f)) {
                                        Text("POS বিক্রি")
                                    }
                                }
                            }
                        }
                    } else {
                        DragonCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("এই বারকোডে কোনো পণ্য যুক্ত নেই", fontWeight = FontWeight.Bold)
                                Text("কোড: $scannedCode", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                Button(onClick = { showAssignDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("বিদ্যমান পণ্যে এই বারকোড যুক্ত করুন")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAssignDialog) {
        var selectedProd by remember { mutableStateOf(products.firstOrNull()) }
        var expanded by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAssignDialog = false },
            title = { Text("পণ্যে বারকোড যুক্ত করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("কোড: $scannedCode", fontWeight = FontWeight.Bold)
                    if (products.isNotEmpty()) {
                        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                            OutlinedTextField(
                                value = selectedProd?.name ?: "",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("পণ্য নির্বাচন করুন") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                products.forEach { p ->
                                    DropdownMenuItem(text = { Text(p.name) }, onClick = { selectedProd = p; expanded = false })
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedProd?.let { onAssignBarcode(it, scannedCode) }
                        showAssignDialog = false
                    },
                    enabled = selectedProd != null
                ) { Text("যুক্ত করুন") }
            },
            dismissButton = {
                TextButton(onClick = { showAssignDialog = false }) { Text("বাতিল") }
            }
        )
    }
}
