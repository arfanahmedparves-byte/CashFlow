package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ReceiptScannerEngine
import com.example.ai.ScannedReceiptResult
import com.example.data.local.*
import com.example.data.repository.SmartFeaturesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface ReceiptScanUiState {
    data object Idle : ReceiptScanUiState
    data object Scanning : ReceiptScanUiState
    data class Success(val result: ScannedReceiptResult) : ReceiptScanUiState
    data class Error(val message: String) : ReceiptScanUiState
}

class SmartFeaturesViewModel(
    private val smartRepo: SmartFeaturesRepository,
    private val onToast: (String) -> Unit
) : ViewModel() {

    private val scannerEngine by lazy { ReceiptScannerEngine() }

    val stockAdjustments: StateFlow<List<StockAdjustmentEntity>> = smartRepo.stockAdjustments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val warehouseStocks: StateFlow<List<WarehouseStockEntity>> = smartRepo.warehouseStocks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockTransfers: StateFlow<List<StockTransferEntity>> = smartRepo.stockTransfers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paymentBreakdowns: StateFlow<List<PaymentBreakdownEntity>> = smartRepo.paymentBreakdowns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chequeInstallments: StateFlow<List<ChequeInstallmentEntity>> = smartRepo.chequeInstallments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashItems: StateFlow<List<TrashItemEntity>> = smartRepo.trashItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bundles: StateFlow<List<ProductBundleEntity>> = smartRepo.bundles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messageTemplates: StateFlow<List<MessageTemplateEntity>> = smartRepo.messageTemplates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashClosings: StateFlow<List<CashClosingEntity>> = smartRepo.cashClosings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val marketSchedules: StateFlow<List<MarketScheduleEntity>> = smartRepo.marketSchedules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val parkedBills: StateFlow<List<ParkedBillEntity>> = smartRepo.parkedBills
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _scanState = MutableStateFlow<ReceiptScanUiState>(ReceiptScanUiState.Idle)
    val scanState: StateFlow<ReceiptScanUiState> = _scanState.asStateFlow()

    init {
        viewModelScope.launch {
            smartRepo.purgeExpiredTrash()
            smartRepo.seedDefaultTemplatesIfEmpty()
        }
    }

    fun recordStockAdjustment(
        kind: String,
        product: ProductEntity,
        quantity: Double,
        unitPrice: Double,
        party: CustomerEntity?,
        partyName: String,
        reason: String
    ) {
        viewModelScope.launch {
            smartRepo.recordStockAdjustment(kind, product, quantity, unitPrice, party, partyName, reason)
            val label = when (kind) {
                StockAdjustmentKind.SALE_RETURN -> "সেলস রিটার্ন সংরক্ষিত ও স্টক আপডেট হয়েছে"
                StockAdjustmentKind.PURCHASE_RETURN -> "পারচেজ রিটার্ন সংরক্ষিত ও স্টক সমন্বয় হয়েছে"
                else -> "ড্যামেজ এন্ট্রি সংরক্ষিত ও স্টক মাইনাস হয়েছে"
            }
            onToast(label)
        }
    }

    fun deleteStockAdjustment(id: Long) {
        viewModelScope.launch {
            smartRepo.deleteStockAdjustment(id)
            onToast("এন্ট্রি মুছে ফেলা হয়েছে")
        }
    }

    fun updateWholesalePrice(product: ProductEntity, wholesalePrice: Double) {
        viewModelScope.launch {
            smartRepo.updateProductWholesalePrice(product, wholesalePrice)
            onToast("\"${product.name}\" এর পাইকারি দাম আপডেট হয়েছে")
        }
    }

    fun updateCreditLimit(customer: CustomerEntity, limit: Double) {
        viewModelScope.launch {
            smartRepo.updateCustomerCreditLimit(customer, limit)
            onToast("\"${customer.name}\" এর ক্রেডিট লিমিট সেভ হয়েছে")
        }
    }

    fun setWarehouseStock(warehouseName: String, product: ProductEntity, quantity: Double) {
        viewModelScope.launch {
            smartRepo.setWarehouseStock(warehouseName, product, quantity)
            onToast("\"$warehouseName\" স্টক আপডেট হয়েছে")
        }
    }

    fun transferWarehouseStock(
        product: ProductEntity,
        from: String,
        to: String,
        qty: Double,
        note: String
    ) {
        viewModelScope.launch {
            smartRepo.transferWarehouseStock(product, from, to, qty, note)
                .onSuccess { onToast("স্টক ট্রান্সফার সফল হয়েছে") }
                .onFailure { onToast(it.message ?: "ট্রান্সফার সফল হয়নি") }
        }
    }

    fun addPaymentBreakdown(
        partyName: String,
        direction: String,
        cash: Double,
        bkash: Double,
        nagad: Double,
        bank: Double,
        note: String
    ) {
        viewModelScope.launch {
            smartRepo.addPaymentBreakdown(partyName, direction, cash, bkash, nagad, bank, note)
            onToast("পেমেন্ট ব্রেকডাউন সংরক্ষিত হয়েছে")
        }
    }

    fun deletePaymentBreakdown(id: Long) {
        viewModelScope.launch {
            smartRepo.deletePaymentBreakdown(id)
            onToast("এন্ট্রি মুছে ফেলা হয়েছে")
        }
    }

    fun addChequeOrInstallment(
        kind: String,
        partyName: String,
        phone: String,
        amount: Double,
        bankOrNote: String,
        dueDateMillis: Long
    ) {
        viewModelScope.launch {
            smartRepo.addChequeOrInstallment(kind, partyName, phone, amount, bankOrNote, dueDateMillis)
            onToast(if (kind == ChequeKind.CHEQUE) "চেক এন্ট্রি যুক্ত হয়েছে" else "কিস্তি এন্ট্রি যুক্ত হয়েছে")
        }
    }

    fun recordChequePayment(id: Long, amount: Double) {
        viewModelScope.launch {
            smartRepo.recordChequePayment(id, amount)
            onToast("পরিশোধ আপডেট হয়েছে")
        }
    }

    fun updateChequeStatus(id: Long, status: String) {
        viewModelScope.launch {
            smartRepo.updateChequeStatus(id, status)
            onToast("স্ট্যাটাস আপডেট হয়েছে")
        }
    }

    fun deleteChequeInstallment(id: Long) {
        viewModelScope.launch {
            smartRepo.deleteChequeInstallment(id)
            onToast("এন্ট্রি মুছে ফেলা হয়েছে")
        }
    }

    fun restoreTrashItem(item: TrashItemEntity) {
        viewModelScope.launch {
            smartRepo.restoreTrashItem(item)
                .onSuccess { onToast("\"${item.displayTitle}\" সফলভাবে পুনরুদ্ধার হয়েছে") }
                .onFailure { onToast("পুনরুদ্ধার করতে সমস্যা হয়েছে") }
        }
    }

    fun deleteTrashPermanently(id: Long) {
        viewModelScope.launch {
            smartRepo.deleteTrashItemPermanently(id)
            onToast("স্থায়ীভাবে মুছে ফেলা হয়েছে")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            smartRepo.emptyTrash()
            onToast("রিসাইকেল বিন খালি করা হয়েছে")
        }
    }

    fun saveBundle(
        name: String,
        sellingPrice: Double,
        components: List<BundleComponentDto>,
        description: String
    ) {
        viewModelScope.launch {
            smartRepo.saveBundle(name, sellingPrice, components, description)
            onToast("বান্ডেল \"$name\" তৈরি হয়েছে")
        }
    }

    fun deleteBundle(id: Long) {
        viewModelScope.launch {
            smartRepo.deleteBundle(id)
            onToast("বান্ডেল মুছে ফেলা হয়েছে")
        }
    }

    fun sellBundle(bundle: ProductBundleEntity, setCount: Int, customer: CustomerEntity?, paidAmount: Double) {
        viewModelScope.launch {
            smartRepo.sellBundle(bundle, setCount, customer, paidAmount)
                .onSuccess { onToast("\"${bundle.name}\" বিক্রি সম্পন্ন ও স্টক মাইনাস হয়েছে") }
                .onFailure { onToast(it.message ?: "বিক্রি করতে সমস্যা হয়েছে") }
        }
    }

    fun saveTemplate(id: Long = 0L, title: String, category: String, body: String) {
        viewModelScope.launch {
            smartRepo.saveTemplate(id, title, category, body)
            onToast("মেসেজ টেমপ্লেট সংরক্ষিত হয়েছে")
        }
    }

    fun deleteTemplate(id: Long) {
        viewModelScope.launch {
            smartRepo.deleteTemplate(id)
            onToast("টেমপ্লেট মুছে ফেলা হয়েছে")
        }
    }

    fun scanReceipt(bitmap: Bitmap) {
        viewModelScope.launch {
            _scanState.value = ReceiptScanUiState.Scanning
            try {
                val res = scannerEngine.scanReceipt(bitmap)
                _scanState.value = ReceiptScanUiState.Success(res)
            } catch (e: TimeoutCancellationException) {
                Log.e("SmartVM", "Receipt scan timed out", e)
                _scanState.value = ReceiptScanUiState.Error("স্ক্যান করতে সময় বেশি লেগেছে। ইন্টারনেট চেক করে আবার চেষ্টা করুন।")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SmartVM", "Receipt scan failed", e)
                _scanState.value = ReceiptScanUiState.Error(
                    e.localizedMessage ?: "রসিদ স্ক্যান করা যায়নি। ইন্টারনেট সংযোগ ও ছবির স্পষ্টতা চেক করুন।"
                )
            }
        }
    }

    fun clearScanState() {
        _scanState.value = ReceiptScanUiState.Idle
    }

    fun importScannedReceiptAsPurchase(result: ScannedReceiptResult) {
        viewModelScope.launch {
            val count = smartRepo.importScannedReceiptAsPurchase(result)
            _scanState.value = ReceiptScanUiState.Idle
            onToast("${count}টি পণ্য ক্রয় ও স্টকে যুক্ত হয়েছে")
        }
    }

    fun saveCashClosing(closing: CashClosingEntity) {
        viewModelScope.launch {
            smartRepo.saveCashClosing(closing)
            onToast("আজকের ক্যাশ ক্লোজিং সংরক্ষিত হয়েছে")
        }
    }

    fun deleteCashClosing(id: Long) {
        viewModelScope.launch {
            smartRepo.deleteCashClosing(id)
            onToast("ক্যাশ ক্লোজিং রেকর্ড মুছে ফেলা হয়েছে")
        }
    }

    fun updateProductBarcode(product: ProductEntity, barcode: String) {
        viewModelScope.launch {
            smartRepo.updateProductBarcode(product, barcode)
            onToast("\"${product.name}\" এ বারকোড যুক্ত হয়েছে")
        }
    }

    fun undoLatestDelete(expectedTitle: String? = null) {
        viewModelScope.launch {
            val latest = trashItems.value.firstOrNull { expectedTitle == null || it.displayTitle.contains(expectedTitle, ignoreCase = true) }
                ?: trashItems.value.firstOrNull()
            if (latest != null) {
                restoreTrashItem(latest)
            } else {
                onToast("ফেরত আনার মতো কোনো আইটেম পাওয়া যায়নি")
            }
        }
    }

    fun saveMarketSchedule(schedule: MarketScheduleEntity) {
        viewModelScope.launch {
            smartRepo.saveMarketSchedule(schedule)
            val msg = if (schedule.id == 0L) "বাজার/হাটের তথ্য যুক্ত হয়েছে" else "বাজার/হাটের তথ্য আপডেট হয়েছে"
            onToast(msg)
        }
    }

    fun deleteMarketSchedule(id: Long) {
        viewModelScope.launch {
            smartRepo.deleteMarketSchedule(id)
            onToast("তালিকা থেকে মুছে ফেলা হয়েছে")
        }
    }

    fun parkBill(bill: ParkedBillEntity) {
        viewModelScope.launch {
            smartRepo.saveParkedBill(bill)
            onToast("বিল হোল্ড করে রাখা হয়েছে (ক্লাউডে ব্যাকআপ হবে)")
        }
    }

    fun deleteParkedBill(id: Long, showToast: Boolean = true) {
        viewModelScope.launch {
            smartRepo.deleteParkedBill(id)
            if (showToast) onToast("হোল্ড বিল মুছে ফেলা হয়েছে")
        }
    }
}

