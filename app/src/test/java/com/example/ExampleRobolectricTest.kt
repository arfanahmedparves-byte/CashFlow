package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DragonDatabase
import com.example.data.local.LineItemDto
import com.example.data.local.PreferencesManager
import com.example.data.local.ProductEntity
import com.example.data.remote.FirestoreCloudSync
import com.example.data.repository.DragonRepository
import com.example.util.BengaliFormat
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name and bengali formatting work properly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("CashFlow", appName)
        assertEquals("৳ ১২,৫০০", BengaliFormat.formatTaka(12500.0))
        assertEquals(450.5, BengaliFormat.parseAmount("৪৫০.৫"), 0.01)
    }

    @Test
    fun `repository starts zeroed and updates stock and ledger on POS sale`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val db = Room.inMemoryDatabaseBuilder(context, DragonDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefs = PreferencesManager(context)
        val cloudSync = FirestoreCloudSync(context)
        val repo = DragonRepository(db, prefs, cloudSync)

        repo.resetDemoData()
        assertEquals(0, repo.customers.first().size)
        assertEquals(0, repo.products.first().size)

        val custId = repo.addCustomer("রহিম", "01711000000", "ঢাকা", openingBalance = 100.0)
        val prodId = repo.saveProduct(
            ProductEntity(
                name = "চাল",
                category = "মুদি",
                brand = "প্রাণ",
                stockUnit = "কেজি",
                purchasePrice = 60.0,
                sellingPrice = 75.0,
                stock = 10.0
            )
        )

        val customer = db.customerDao().getById(custId)!!
        val product = db.productDao().getById(prodId)!!

        repo.completeSale(
            customer = customer,
            items = listOf(
                LineItemDto(
                    productId = product.id,
                    productName = product.name,
                    unit = product.stockUnit,
                    rate = product.sellingPrice,
                    quantity = 2.0,
                    total = product.sellingPrice * 2.0
                )
            ),
            discount = 0.0,
            paidAmount = 0.0
        )

        val updatedProduct = db.productDao().getById(product.id)!!
        val updatedCustomer = db.customerDao().getById(customer.id)!!
        assertEquals(8.0, updatedProduct.stock, 0.01)
        assertEquals(250.0, updatedCustomer.currentBalance, 0.01)

        db.close()
    }
}
