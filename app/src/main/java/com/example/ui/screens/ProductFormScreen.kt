package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.OriginCountries
import com.example.ui.components.AddCustomIngredientDialog
import com.example.ui.components.AddSimpleReferenceDialog
import com.example.ui.components.CountryOriginPickerDialog
import com.example.ui.components.CurrencyPickerDialog
import com.example.ui.components.DosageFormPickerDialog
import com.example.ui.components.ImageZoomViewerDialog
import com.example.ui.components.SupplierEditorDialog
import com.example.ui.components.SupplierPickerDialog
import com.example.ui.components.UnitPickerDialog
import com.example.ui.viewmodel.NahbalViewModel
import com.example.util.DateUtils
import com.example.util.FormatUtils
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductFormScreen(
    isEditing: Boolean,
    viewModel: NahbalViewModel,
    onNavigateBack: () -> Unit,
    onSaved: (Long) -> Unit
) {
    val context = LocalContext.current
    val draft by viewModel.formDraft.collectAsStateWithLifecycle()
    val suppliers by viewModel.allSuppliers.collectAsStateWithLifecycle()
    val units by viewModel.units.collectAsStateWithLifecycle()
    val dosageForms by viewModel.dosageForms.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val suggestions by viewModel.ingredientSuggestions.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val isProcessingMedia by viewModel.isProcessingMedia.collectAsStateWithLifecycle()

    var showSupplierPicker by remember { mutableStateOf(false) }
    var showAddSupplierDialog by remember { mutableStateOf(false) }
    var showUnitPicker by remember { mutableStateOf(false) }
    var showAddUnitDialog by remember { mutableStateOf(false) }
    var showDosagePicker by remember { mutableStateOf(false) }
    var showAddDosageDialog by remember { mutableStateOf(false) }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var showAddIngredientDialog by remember { mutableStateOf(false) }
    var showExpiryDatePicker by remember { mutableStateOf(false) }
    var showQuotationDatePicker by remember { mutableStateOf(false) }
    var showZoomPreview by remember { mutableStateOf(false) }
    var showPermissionDeniedDialog by remember { mutableStateOf<String?>(null) }

    // Survives Activity destruction/recreation while external camera app is open!
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }

    // Zero-permission Photo Picker (works on modern Android galleries)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachImageFromUri(uri)
        }
    }

    // Zero-permission Document/File Manager image picker (compatible with ALL Android versions & file managers)
    val documentImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachImageFromUri(uri)
        }
    }

    // Camera capture launcher reading direct local File first, URI fallback second
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUriString?.let { Uri.parse(it) }
        val filePath = pendingCameraFilePath
        if (success) {
            viewModel.attachCameraImage(uri, filePath)
        } else {
            // Some OEM camera apps write the file yet report non-OK result; rescue if non-empty
            val file = filePath?.let { File(it) }
            if (file != null && file.exists() && file.length() > 0L) {
                viewModel.attachCameraImage(uri, filePath)
            } else {
                file?.delete()
            }
        }
        pendingCameraUriString = null
        pendingCameraFilePath = null
    }

    fun launchCameraNow() {
        try {
            val (uri, file) = viewModel.createTempCameraUri()
            pendingCameraUriString = uri.toString()
            pendingCameraFilePath = file.absolutePath
            cameraLauncher.launch(uri)
        } catch (_: Exception) {
            pendingCameraFilePath?.let { File(it).delete() }
            pendingCameraUriString = null
            pendingCameraFilePath = null
            showPermissionDeniedDialog = "تعذر فتح تطبيق الكاميرا على هذا الجهاز. يمكنك اختيار صورة من المعرض أو مدير الملفات."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraNow()
        } else {
            showPermissionDeniedDialog = "تم رفض صلاحية الكاميرا. يمكنك منحها من إعدادات التطبيق أو اختيار صورة من المعرض أو مدير الملفات."
        }
    }

    val selectedSupplierName = suppliers.firstOrNull { it.id == draft.supplierId }?.name
    val selectedCurrency = currencies.firstOrNull { it.code == draft.currencyCode }
    val validDraftImage = remember(draft.imagePath) {
        draft.imagePath?.takeIf { File(it).exists() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEditing) "تعديل الصنف" else "إضافة صنف جديد",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("form_back_btn")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "رجوع")
                    }
                },
                actions = {
                    Button(
                        onClick = { viewModel.saveCurrentProduct(onSaved) },
                        enabled = !isSaving && !isProcessingMedia,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("form_save_btn")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("حفظ")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isProcessingMedia) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // 1. صورة الصنف (كاميرا + معرض صور + مدير ملفات — معالجة موثوقة لجميع الأجهزة)
            FormSectionCard(title = "1. صورة الصنف") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = validDraftImage != null) { showZoomPreview = true },
                        contentAlignment = Alignment.Center
                    ) {
                        if (validDraftImage != null) {
                            val file = remember(validDraftImage) { File(validDraftImage) }
                            val previewReq = remember(file.absolutePath, file.lastModified()) {
                                ImageRequest.Builder(context)
                                    .data(file)
                                    .memoryCacheKey("form_${file.absolutePath}_${file.lastModified()}")
                                    .crossfade(true)
                                    .build()
                            }
                            AsyncImage(
                                model = previewReq,
                                contentDescription = "معاينة صورة الصنف — اضغط للتكبير",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Medication,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    launchCameraNow()
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("form_camera_btn")
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (validDraftImage == null) "التقاط بالكاميرا" else "استبدال بالكاميرا")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    } catch (_: Exception) {
                                        // Fallback directly to SAF file picker if Photo Picker unavailable
                                        try {
                                            documentImageLauncher.launch(arrayOf("image/*"))
                                        } catch (_: Exception) {
                                            showPermissionDeniedDialog = "تعذر فتح معرض الصور على هذا الجهاز."
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("form_gallery_btn")
                            ) {
                                Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("المعرض", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    try {
                                        documentImageLauncher.launch(arrayOf("image/*"))
                                    } catch (_: Exception) {
                                        showPermissionDeniedDialog = "تعذر فتح مدير الملفات على هذا الجهاز."
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("form_files_btn")
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("الملفات", maxLines = 1)
                            }
                        }
                        if (validDraftImage != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(onClick = { showZoomPreview = true }) {
                                    Text("معاينة بالحجم الكامل")
                                }
                                IconButton(
                                    onClick = viewModel::removeDraftImage,
                                    modifier = Modifier.testTag("form_remove_image_btn")
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "حذف الصورة",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. اسم المورد (Supplier ID)
            FormSectionCard(title = "2. اسم المورد *") {
                SelectorField(
                    value = selectedSupplierName.orEmpty(),
                    placeholder = "اختر المورد أو أضف موردًا جديدًا...",
                    leadingIcon = Icons.Outlined.Business,
                    onClick = { showSupplierPicker = true },
                    modifier = Modifier.testTag("form_supplier_selector")
                )
            }

            // 3. اسم الصنف باللغة العربية + 4. اسم الصنف باللغة الإنجليزية
            FormSectionCard(title = "3-4. اسم الصنف") {
                OutlinedTextField(
                    value = draft.nameAr,
                    onValueChange = { v -> viewModel.updateDraft { it.copy(nameAr = v) } },
                    label = { Text("3. اسم الصنف باللغة العربية *") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_name_ar_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = draft.nameEn,
                        onValueChange = { v -> viewModel.updateDraft { it.copy(nameEn = v) } },
                        label = { Text("4. Product Name (English)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("form_name_en_input")
                    )
                }
            }

            // 5. تركيز العلاج + 6. وحدة قياس التركيز
            FormSectionCard(title = "5-6. تركيز العلاج ووحدة القياس") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = draft.strengthValueText,
                            onValueChange = { v -> viewModel.updateDraft { it.copy(strengthValueText = v) } },
                            label = { Text("5. التركيز (مثال 500)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("form_strength_input")
                        )
                    }
                    SelectorField(
                        value = FormatUtils.ltr(draft.strengthUnit),
                        placeholder = "6. الوحدة",
                        onClick = { showUnitPicker = true },
                        modifier = Modifier
                            .width(142.dp)
                            .testTag("form_unit_selector")
                    )
                }
            }

            // 7. المادة العلمية بالعربية + 8. المادة العلمية بالإنجليزية
            FormSectionCard(title = "7-8. المادة العلمية (بحث ذكي فوري)") {
                OutlinedTextField(
                    value = draft.ingredientAr,
                    onValueChange = { v ->
                        viewModel.updateDraft {
                            it.copy(
                                ingredientAr = v,
                                selectedIngredientIds = emptyList(),
                                isCompoundIngredient = false,
                                compoundComponents = ""
                            )
                        }
                        viewModel.onIngredientSearchChanged(v)
                    },
                    label = { Text("7. المادة العلمية باللغة العربية") },
                    leadingIcon = { Icon(Icons.Outlined.Science, contentDescription = null) },
                    trailingIcon = {
                        if (draft.ingredientAr.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    viewModel.updateDraft {
                                        it.copy(ingredientAr = "", selectedIngredientIds = emptyList())
                                    }
                                    viewModel.clearIngredientSuggestions()
                                }
                            ) {
                                Icon(Icons.Outlined.Clear, contentDescription = "مسح")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_ingredient_ar_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = draft.ingredientEn,
                        onValueChange = { v ->
                            viewModel.updateDraft {
                                it.copy(
                                    ingredientEn = v,
                                    selectedIngredientIds = emptyList(),
                                    isCompoundIngredient = false,
                                    compoundComponents = ""
                                )
                            }
                            viewModel.onIngredientSearchChanged(v)
                        },
                        label = { Text("8. Active Ingredient (English)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("form_ingredient_en_input")
                    )
                }

                AnimatedVisibility(visible = suggestions.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    ) {
                        Column {
                            suggestions.take(8).forEachIndexed { idx, sug ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.selectIngredientSuggestion(sug) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("ingredient_suggestion_${sug.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${sug.nameAr}  —  ${FormatUtils.ltr(sug.nameEn)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (sug.isCompound) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "مركبة",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (!sug.matchedAlias.isNullOrBlank()) {
                                        Text(
                                            text = "اسم بديل: ${sug.matchedAlias}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (idx < suggestions.take(8).lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }

                if (draft.isCompoundIngredient && draft.compoundComponents.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "مكونات المادة المركبة: ${FormatUtils.ltr(draft.compoundComponents.replace("|", " + "))}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                TextButton(
                    onClick = { showAddIngredientDialog = true },
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("إضافة مادة علمية جديدة يدويًا")
                }
            }

            // 9. كمية الصنف + 10. الشكل العلاجي + 11. بلد المنشأ
            FormSectionCard(title = "9-11. الكمية والشكل العلاجي وبلد المنشأ") {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = draft.quantityText,
                        onValueChange = { v -> viewModel.updateDraft { it.copy(quantityText = v) } },
                        label = { Text("9. كمية الصنف (المخزون)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("form_quantity_input")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                SelectorField(
                    value = if (draft.dosageFormAr.isNotBlank()) {
                        "${draft.dosageFormAr} — ${FormatUtils.ltr(draft.dosageFormEn)}"
                    } else "",
                    placeholder = "10. اختر الشكل العلاجي...",
                    onClick = { showDosagePicker = true },
                    modifier = Modifier.testTag("form_dosage_selector")
                )
                Spacer(modifier = Modifier.height(10.dp))
                val originDisplay = remember(draft.countryOfOrigin) {
                    val trimmed = draft.countryOfOrigin.trim()
                    if (trimmed.isEmpty()) ""
                    else {
                        val flag = OriginCountries.flagFor(trimmed)
                        if (flag.isNotEmpty()) "$flag  $trimmed" else trimmed
                    }
                }
                SelectorField(
                    value = originDisplay,
                    placeholder = "11. بلد المنشأ (الهند، اليمن، ألمانيا...)",
                    leadingIcon = Icons.Outlined.Public,
                    onClick = { showCountryPicker = true },
                    modifier = Modifier.testTag("form_country_selector")
                )
            }

            // 12. سعر الصنف + 13. العملة
            FormSectionCard(title = "12-13. السعر والعملة") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = draft.priceText,
                            onValueChange = { v -> viewModel.updateDraft { it.copy(priceText = v) } },
                            label = { Text("12. سعر الصنف") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("form_price_input")
                        )
                    }
                    SelectorField(
                        value = selectedCurrency?.let { "${it.flagEmoji} ${FormatUtils.ltr(it.code)}" }
                            ?: FormatUtils.ltr(draft.currencyCode),
                        placeholder = "13. العملة",
                        onClick = { showCurrencyPicker = true },
                        modifier = Modifier
                            .width(142.dp)
                            .testTag("form_currency_selector")
                    )
                }
            }

            // 14. تاريخ انتهاء الصلاحية + 15. تاريخ عرض السعر (افتراضيًا اليوم عند الإضافة)
            FormSectionCard(title = "14-15. التواريخ") {
                DateSelectorRow(
                    label = "14. تاريخ انتهاء الصلاحية (اختياري)",
                    epochDay = draft.expiryDateEpochDay,
                    onPick = { showExpiryDatePicker = true },
                    onClear = { viewModel.updateDraft { it.copy(expiryDateEpochDay = null) } },
                    testTag = "form_expiry_date_btn"
                )
                Spacer(modifier = Modifier.height(10.dp))
                DateSelectorRow(
                    label = "15. تاريخ عرض سعر الصنف (افتراضيًا اليوم)",
                    epochDay = draft.quotationDateEpochDay,
                    onPick = { showQuotationDatePicker = true },
                    onClear = { viewModel.updateDraft { it.copy(quotationDateEpochDay = null) } },
                    testTag = "form_quotation_date_btn"
                )
            }

            // Optional notes
            FormSectionCard(title = "ملاحظات إضافية (اختياري)") {
                OutlinedTextField(
                    value = draft.notes,
                    onValueChange = { v -> viewModel.updateDraft { it.copy(notes = v) } },
                    placeholder = { Text("رقم التشغيلة أو شروط الحفظ أو أي ملاحظات...") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = { viewModel.saveCurrentProduct(onSaved) },
                enabled = !isSaving && !isProcessingMedia,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("form_bottom_save_btn")
            ) {
                Icon(Icons.Outlined.Save, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isEditing) "حفظ التعديلات" else "حفظ الصنف", style = MaterialTheme.typography.titleMedium)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // Dialogs
    if (showSupplierPicker) {
        SupplierPickerDialog(
            suppliers = suppliers,
            selectedSupplierId = draft.supplierId,
            includeAllOption = false,
            onSelect = { id -> viewModel.updateDraft { it.copy(supplierId = id) } },
            onDismiss = { showSupplierPicker = false },
            onAddNewSupplier = {
                showSupplierPicker = false
                showAddSupplierDialog = true
            }
        )
    }
    if (showAddSupplierDialog) {
        SupplierEditorDialog(
            onDismiss = { showAddSupplierDialog = false },
            onSave = { name, phone, email, address, notes ->
                viewModel.saveSupplier(
                    name = name,
                    phone = phone,
                    email = email,
                    address = address,
                    notes = notes,
                    selectInForm = true
                ) { showAddSupplierDialog = false }
            }
        )
    }
    if (showUnitPicker) {
        UnitPickerDialog(
            units = units,
            selectedSymbol = draft.strengthUnit,
            onSelect = { unit -> viewModel.updateDraft { it.copy(strengthUnit = unit.symbol) } },
            onDismiss = { showUnitPicker = false },
            onAddCustomUnit = {
                showUnitPicker = false
                showAddUnitDialog = true
            }
        )
    }
    if (showAddUnitDialog) {
        AddSimpleReferenceDialog(
            title = "إضافة وحدة قياس جديدة",
            primaryLabel = "الرمز (مثال: mcg/ml) *",
            secondaryLabel = "الاسم بالعربية",
            thirdLabel = "الاسم بالإنجليزية",
            onDismiss = { showAddUnitDialog = false },
            onSave = { sym, ar, en ->
                viewModel.addCustomUnit(sym, ar, en)
                showAddUnitDialog = false
            }
        )
    }
    if (showDosagePicker) {
        DosageFormPickerDialog(
            forms = dosageForms,
            selectedId = draft.dosageFormId,
            selectedAr = draft.dosageFormAr,
            onSelect = { form ->
                viewModel.updateDraft {
                    it.copy(
                        dosageFormId = form.id,
                        dosageFormAr = form.nameAr,
                        dosageFormEn = form.nameEn
                    )
                }
            },
            onDismiss = { showDosagePicker = false },
            onAddCustomForm = {
                showDosagePicker = false
                showAddDosageDialog = true
            }
        )
    }
    if (showAddDosageDialog) {
        AddSimpleReferenceDialog(
            title = "إضافة شكل علاجي جديد",
            primaryLabel = "الاسم بالعربية *",
            secondaryLabel = "الاسم بالإنجليزية",
            onDismiss = { showAddDosageDialog = false },
            onSave = { ar, en, _ ->
                viewModel.addCustomDosageForm(ar, en)
                showAddDosageDialog = false
            }
        )
    }
    if (showCountryPicker) {
        CountryOriginPickerDialog(
            selectedCountry = draft.countryOfOrigin,
            onSelect = { country ->
                viewModel.updateDraft { it.copy(countryOfOrigin = country) }
            },
            onDismiss = { showCountryPicker = false }
        )
    }
    if (showCurrencyPicker) {
        CurrencyPickerDialog(
            currencies = currencies,
            selectedCode = draft.currencyCode,
            onSelect = { cur -> viewModel.updateDraft { it.copy(currencyCode = cur.code) } },
            onDismiss = { showCurrencyPicker = false }
        )
    }
    if (showAddIngredientDialog) {
        AddCustomIngredientDialog(
            initialAr = draft.ingredientAr,
            initialEn = draft.ingredientEn,
            onDismiss = { showAddIngredientDialog = false },
            onSave = { ar, en, isComp, comps ->
                viewModel.addCustomIngredient(ar, en, isComp, comps)
                showAddIngredientDialog = false
            }
        )
    }
    if (showExpiryDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = draft.expiryDateEpochDay?.let { DateUtils.epochDayToUtcMillis(it) }
        )
        DatePickerDialog(
            onDismissRequest = { showExpiryDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { millis ->
                            viewModel.updateDraft {
                                it.copy(expiryDateEpochDay = DateUtils.utcMillisToEpochDay(millis))
                            }
                        }
                        showExpiryDatePicker = false
                    }
                ) { Text("اختيار") }
            },
            dismissButton = {
                TextButton(onClick = { showExpiryDatePicker = false }) { Text("إلغاء") }
            }
        ) { DatePicker(state = state) }
    }
    if (showQuotationDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (draft.quotationDateEpochDay ?: DateUtils.todayEpochDay()).let {
                DateUtils.epochDayToUtcMillis(it)
            }
        )
        DatePickerDialog(
            onDismissRequest = { showQuotationDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { millis ->
                            viewModel.updateDraft {
                                it.copy(quotationDateEpochDay = DateUtils.utcMillisToEpochDay(millis))
                            }
                        }
                        showQuotationDatePicker = false
                    }
                ) { Text("اختيار") }
            },
            dismissButton = {
                TextButton(onClick = { showQuotationDatePicker = false }) { Text("إلغاء") }
            }
        ) { DatePicker(state = state) }
    }
    if (showZoomPreview && validDraftImage != null) {
        ImageZoomViewerDialog(
            imagePath = validDraftImage,
            fallbackThumbnailPath = draft.thumbnailPath,
            title = draft.nameAr.ifBlank { draft.nameEn.ifBlank { "صورة الصنف" } },
            onDismiss = { showZoomPreview = false }
        )
    }
    showPermissionDeniedDialog?.let { message ->
        AlertDialog(
            onDismissRequest = { showPermissionDeniedDialog = null },
            title = { Text("تنبيه الصلاحيات") },
            text = { Text(message) },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionDeniedDialog = null
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    }
                ) { Text("فتح الإعدادات") }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDeniedDialog = null }) { Text("حسنًا") }
            }
        )
    }
}

@Composable
private fun FormSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SelectorField(
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = value.ifBlank { placeholder },
                style = MaterialTheme.typography.bodyMedium,
                color = if (value.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DateSelectorRow(
    label: String,
    epochDay: Long?,
    onPick: () -> Unit,
    onClear: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clickable(onClick = onPick)
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (epochDay != null) FormatUtils.ltr(DateUtils.formatFullDate(epochDay)) else "غير محدد",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (epochDay != null) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (epochDay != null) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (epochDay != null) {
            IconButton(onClick = onClear) {
                Icon(Icons.Outlined.Clear, contentDescription = "مسح التاريخ")
            }
        }
    }
}
