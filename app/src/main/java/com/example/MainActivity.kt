package com.example

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil.compose.AsyncImage
import com.example.data.local.DragonDatabase
import com.example.data.local.PreferencesManager
import com.example.data.local.ShopSettings
import com.example.data.remote.FirestoreCloudSync
import com.example.data.repository.DragonRepository
import com.example.ui.components.*
import com.example.ui.navigation.Routes
import com.example.ui.screens.*
import com.example.ui.theme.DragonEnterpriseTheme
import com.example.ui.theme.LocalDragonColors
import com.example.ui.viewmodel.DragonViewModel
import com.example.util.ImageUtils
import com.example.util.LocalAppStrings
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            AppNavigation()
        }
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    Box(modifier = Modifier.fillMaxSize()) {
        if (user != null) {
            key(user.uid) {
                DragonEnterpriseApp(user = user)
            }
        } else {
            AuthScreen(onAuthSuccess = { /* authStateFlow updates automatically */ })
        }
    }
}

private data class BottomTabItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: String,
    val isModalAction: Boolean = false
)

@Composable
fun DragonEnterpriseApp(
    user: FirebaseUser,
    vm: DragonViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestore = FirebaseFirestore.getInstance(databaseId)
                val db = DragonDatabase.getInstance(app)
                val prefs = PreferencesManager(app)
                val cloudSync = FirestoreCloudSync(firestore)
                val repository = DragonRepository(app, db, prefs, cloudSync)
                DragonViewModel(
                    repository = repository,
                    user = user,
                    imageCompressor = { uri -> ImageUtils.compressAndSaveReceiptImage(app, uri) },
                    themeImageCompressor = { uri -> ImageUtils.compressAndSaveThemeImage(app, uri) }
                )
            }
        }
    )
) {
    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> vm.onAppForeground()
                Lifecycle.Event.ON_STOP -> vm.onAppBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val settings by vm.settings.collectAsStateWithLifecycle()

    DragonEnterpriseTheme(settings = settings) {
        MainAppShell(
            user = user,
            settings = settings,
            vm = vm,
            credentialManager = credentialManager
        )
    }
}

@Composable
private fun MainAppShell(
    user: FirebaseUser,
    settings: ShopSettings,
    vm: DragonViewModel,
    credentialManager: CredentialManager
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showQuickEntrySheet by remember { mutableStateOf(false) }
    var showNotificationsSheet by remember { mutableStateOf(false) }
    var showNewPartyModal by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val s = LocalAppStrings.current
    val bottomTabs = remember(s) {
        listOf(
            BottomTabItem(s.tabHisabPay, Icons.Filled.Payments, Icons.Outlined.Payments, Routes.HISAB_PAY),
            BottomTabItem(s.tabAiAgent, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, Routes.AI_AGENT),
            BottomTabItem(s.tabHome, Icons.Filled.Home, Icons.Outlined.Home, Routes.HOME),
            BottomTabItem(s.tabCashbox, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, Routes.CASHBOX),
            BottomTabItem(s.tabNewParty, Icons.Filled.PersonAdd, Icons.Outlined.PersonAdd, "modal_new_party", isModalAction = true)
        )
    }

    val showBottomBar = currentRoute in setOf(
        Routes.HOME,
        Routes.HISAB_PAY,
        Routes.AI_AGENT,
        Routes.CASHBOX
    )

    fun navigateSingleTop(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val ext = LocalDragonColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ext.solidBackground)
    ) {
        if (ext.hasBackgroundPhoto && !ext.themePhotoPath.isNullOrBlank()) {
            AsyncImage(
                model = File(ext.themePhotoPath!!),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = currentRoute == Routes.HOME,
            drawerContent = {
                DragonDrawerContent(
                    settings = settings,
                    userEmail = user.email.orEmpty(),
                    userDisplayName = user.displayName.orEmpty(),
                    onToggleDarkMode = { vm.toggleDarkMode() },
                    onSetLanguage = { lang -> vm.setAppLanguage(lang) },
                    onUpdateShopProfile = { n, p, a -> vm.updateShopProfile(n, p, a) },
                    onSyncNow = { vm.syncNow() },
                    onNavigate = { r -> navController.navigate(r) },
                    onSignOut = {
                        scope.launch {
                            withContext(NonCancellable) {
                                vm.prepareForSignOut()
                                try {
                                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                                } catch (e: Exception) {
                                    Log.w("Auth", "Failed to clear credential state: ${e.message}")
                                } finally {
                                    Firebase.auth.signOut()
                                }
                            }
                        }
                    },
                    onCloseDrawer = { scope.launch { drawerState.close() } }
                )
            }
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showBottomBar) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            bottomTabs.forEach { tab ->
                                val selected = !tab.isModalAction && currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (tab.isModalAction) {
                                            showNewPartyModal = true
                                        } else {
                                            navigateSingleTop(tab.route)
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    )
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.padding(innerPadding),
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None }
                ) {
                    composable(Routes.HOME) {
                        val summary by vm.summary.collectAsStateWithLifecycle()
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
                        val isSyncing by vm.isSyncing.collectAsStateWithLifecycle()
                        HomeScreen(
                            settings = settings,
                            summary = summary,
                            customers = customers,
                            searchQuery = searchQuery,
                            isSyncing = isSyncing,
                            onSearchChange = { vm.updateSearchQuery(it) },
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onSyncClick = { vm.syncNow() },
                            onNotificationsClick = { showNotificationsSheet = true },
                            onQuickEntryClick = { showQuickEntrySheet = true },
                            onNavigate = { route ->
                                if (route in setOf(Routes.HISAB_PAY, Routes.AI_AGENT, Routes.CASHBOX)) {
                                    navigateSingleTop(route)
                                } else {
                                    navController.navigate(route)
                                }
                            },
                            onOpenCustomerLedger = { cid ->
                                navController.navigate(Routes.customerLedger(cid))
                            }
                        )
                    }

                    composable(Routes.HISAB_PAY) {
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val allLedgerEntries by vm.allLedgerEntries.collectAsStateWithLifecycle()
                        DueCollectionScreen(
                            customers = customers,
                            ledgerEntries = allLedgerEntries,
                            showBackButton = false,
                            onBack = { navigateSingleTop(Routes.HOME) },
                            onRecordCollection = { cid, amt, method, note ->
                                vm.recordDueCollection(cid, amt, method, note)
                            }
                        )
                    }

                    composable(Routes.AI_AGENT) {
                        val aiMessages by vm.aiMessages.collectAsStateWithLifecycle()
                        val aiUiState by vm.aiUiState.collectAsStateWithLifecycle()
                        val selectedAiContact by vm.selectedAiContact.collectAsStateWithLifecycle()
                        AiAgentScreen(
                            messages = aiMessages,
                            aiUiState = aiUiState,
                            selectedContact = selectedAiContact,
                            onSelectContact = { vm.selectAiContact(it) },
                            onBack = { navigateSingleTop(Routes.HOME) },
                            onSubmitCommand = { prompt -> vm.submitAiCommand(prompt) },
                            onClearChat = { vm.clearAiChat() },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(Routes.CASHBOX) {
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val sales by vm.sales.collectAsStateWithLifecycle()
                        val allLedgerEntries by vm.allLedgerEntries.collectAsStateWithLifecycle()
                        val purchases by vm.purchases.collectAsStateWithLifecycle()
                        val staffAdvances by vm.staffAdvances.collectAsStateWithLifecycle()
                        StatementCashboxScreen(
                            customers = customers,
                            sales = sales,
                            ledgerEntries = allLedgerEntries,
                            purchases = purchases,
                            staffAdvances = staffAdvances,
                            onBack = { navigateSingleTop(Routes.HOME) },
                            onOpenCustomerLedger = { cid ->
                                navController.navigate(Routes.customerLedger(cid))
                            }
                        )
                    }

                    composable(Routes.CUSTOMERS) {
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val allLedgerEntries by vm.allLedgerEntries.collectAsStateWithLifecycle()
                        CustomersScreen(
                            customers = customers,
                            ledgerEntries = allLedgerEntries,
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onAddCustomer = { name, phone, addr, opening ->
                                vm.addCustomer(name, phone, addr, opening)
                            },
                            onOpenQuickEntry = { cid ->
                                navController.navigate(Routes.customerQuickEntry(cid))
                            },
                            onOpenLedger = { cid ->
                                navController.navigate(Routes.customerLedger(cid))
                            },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(
                        route = Routes.CUSTOMER_QUICK_ENTRY,
                        arguments = listOf(navArgument("customerId") { type = NavType.LongType })
                    ) { backStack ->
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val customerId = backStack.arguments?.getLong("customerId") ?: -1L
                        val customer = customers.firstOrNull { it.id == customerId }
                        CustomerQuickEntryScreen(
                            customer = customer,
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onOpenAllLedger = {
                                navController.navigate(Routes.customerLedger(customerId))
                            },
                            onOpenInvoice = { entryId ->
                                navController.navigate(Routes.ledgerInvoice(customerId, entryId))
                            },
                            onUpdateCustomer = { updated -> vm.updateCustomer(updated) },
                            onDeleteCustomer = {
                                customer?.let {
                                    vm.deleteCustomer(it)
                                    navController.popBackStack()
                                }
                            },
                            onAddEntry = { type, saleAmt, depAmt, desc, method, photo, ts, onEntryCreated ->
                                vm.addLedgerEntry(customerId, type, saleAmt, depAmt, desc, method, photo, ts, onEntryCreated)
                            },
                            onCompressPhoto = { uri -> vm.compressReceiptImage(uri) },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(
                        route = Routes.CUSTOMER_LEDGER,
                        arguments = listOf(navArgument("customerId") { type = NavType.LongType })
                    ) { backStack ->
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val customerId = backStack.arguments?.getLong("customerId") ?: -1L
                        val customer = customers.firstOrNull { it.id == customerId }
                        val entries by vm.observeCustomerLedger(customerId)
                            .collectAsStateWithLifecycle(initialValue = emptyList())

                        CustomerLedgerScreen(
                            customer = customer,
                            entries = entries,
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onAddEntry = { type, saleAmt, depAmt, desc, method, photo, ts, onEntryCreated ->
                                vm.addLedgerEntry(customerId, type, saleAmt, depAmt, desc, method, photo, ts, onEntryCreated)
                            },
                            onOpenInvoice = { entryId ->
                                navController.navigate(Routes.ledgerInvoice(customerId, entryId))
                            },
                            onDeleteEntry = { entryId ->
                                vm.deleteLedgerEntry(entryId, customerId)
                            },
                            onUpdateCustomer = { updated ->
                                vm.updateCustomer(updated)
                            },
                            onDeleteCustomer = {
                                customer?.let {
                                    vm.deleteCustomer(it)
                                    if (!navController.popBackStack(Routes.CUSTOMERS, inclusive = false)) {
                                        navController.popBackStack()
                                    }
                                }
                            },
                            onUpdatePromisedDate = { dateMillis ->
                                vm.updateCustomerPromisedDate(customerId, dateMillis)
                            },
                            onCompressPhoto = { uri -> vm.compressReceiptImage(uri) },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(
                        route = Routes.LEDGER_INVOICE,
                        arguments = listOf(
                            navArgument("customerId") { type = NavType.LongType },
                            navArgument("entryId") { type = NavType.LongType }
                        )
                    ) { backStack ->
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val customerId = backStack.arguments?.getLong("customerId") ?: -1L
                        val entryId = backStack.arguments?.getLong("entryId") ?: -1L
                        val customer = customers.firstOrNull { it.id == customerId }
                        val entries by vm.observeCustomerLedger(customerId)
                            .collectAsStateWithLifecycle(initialValue = emptyList())

                        LedgerInvoiceScreen(
                            customer = customer,
                            entries = entries,
                            entryId = entryId,
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onUpdateEntry = { updated -> vm.updateLedgerEntry(updated) },
                            onDeleteEntry = { eid -> vm.deleteLedgerEntry(eid, customerId) },
                            onCompressPhoto = { uri -> vm.compressReceiptImage(uri) },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(Routes.SUPPLIERS) {
                        val suppliers by vm.suppliers.collectAsStateWithLifecycle()
                        val supplierTransactions by vm.supplierTransactions.collectAsStateWithLifecycle()
                        SuppliersScreen(
                            suppliers = suppliers,
                            transactions = supplierTransactions,
                            onBack = { navController.popBackStack() },
                            onSaveSupplier = { eid, name, eType, comp, phone, addr, cat, notesTxt, dir, amt, desc, ts ->
                                vm.saveSupplier(eid, name, eType, comp, phone, addr, cat, notesTxt, dir, amt, desc, ts)
                            },
                            onAddSupplierTx = { sid, dir, amt, desc, ts ->
                                vm.addSupplierTransaction(sid, dir, amt, desc, ts)
                            },
                            onDeleteSupplier = { sup ->
                                vm.deleteSupplier(sup)
                            }
                        )
                    }

                    composable(Routes.PRODUCTS) {
                        val products by vm.products.collectAsStateWithLifecycle()
                        val catalogTags by vm.catalogTags.collectAsStateWithLifecycle()
                        ProductsScreen(
                            products = products,
                            catalogTags = catalogTags,
                            onBack = { navController.popBackStack() },
                            onOpenProductDetail = { pid -> navController.navigate(Routes.productDetail(pid)) },
                            onSaveProduct = { vm.saveProduct(it) },
                            onDeleteProduct = { vm.deleteProduct(it) },
                            onAddCatalogTag = { kind, name -> vm.addCatalogTag(kind, name) },
                            onDeleteCatalogTag = { id -> vm.deleteCatalogTag(id) }
                        )
                    }

                    composable(
                        route = Routes.PRODUCT_DETAIL,
                        arguments = listOf(navArgument("productId") { type = NavType.LongType })
                    ) { backStack ->
                        val products by vm.products.collectAsStateWithLifecycle()
                        val catalogTags by vm.catalogTags.collectAsStateWithLifecycle()
                        val purchases by vm.purchases.collectAsStateWithLifecycle()
                        val sales by vm.sales.collectAsStateWithLifecycle()
                        val productId = backStack.arguments?.getLong("productId") ?: -1L
                        val product = products.firstOrNull { it.id == productId }
                        ProductDetailScreen(
                            product = product,
                            products = products,
                            catalogTags = catalogTags,
                            purchases = purchases,
                            sales = sales,
                            onBack = { navController.popBackStack() },
                            onSaveProduct = { vm.saveProduct(it) },
                            onDeleteProduct = { vm.deleteProduct(it) },
                            onRecordPurchase = { pid, qty, cost, sup, note ->
                                vm.recordPurchase(pid, qty, cost, sup, note)
                            },
                            onAddCatalogTag = { kind, name -> vm.addCatalogTag(kind, name) },
                            onDeleteCatalogTag = { id -> vm.deleteCatalogTag(id) }
                        )
                    }

                    composable(Routes.POS_SALE) {
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val products by vm.products.collectAsStateWithLifecycle()
                        val catalogTags by vm.catalogTags.collectAsStateWithLifecycle()
                        PosSaleScreen(
                            customers = customers,
                            products = products,
                            catalogTags = catalogTags,
                            onBack = { navController.popBackStack() },
                            onAddCustomer = { name, phone, addr, opening, onDone ->
                                vm.addCustomer(name, phone, addr, opening, onDone)
                            },
                            onSaveProduct = { prod, onDone ->
                                vm.saveProduct(prod, onDone)
                            },
                            onAddCatalogTag = { kind, name -> vm.addCatalogTag(kind, name) },
                            onDeleteCatalogTag = { id -> vm.deleteCatalogTag(id) },
                            onCompleteSale = { cust, items, disc, paid, ts, onDone ->
                                vm.completeSale(cust, items, disc, paid, ts, onDone)
                            },
                            onOpenInvoicePrinter = { saleId ->
                                navController.navigate(Routes.printer(saleId))
                            },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(Routes.ORDERS) {
                        val orders by vm.orders.collectAsStateWithLifecycle()
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val products by vm.products.collectAsStateWithLifecycle()
                        val catalogTags by vm.catalogTags.collectAsStateWithLifecycle()
                        OrdersScreen(
                            orders = orders,
                            customers = customers,
                            products = products,
                            catalogTags = catalogTags,
                            onBack = { navController.popBackStack() },
                            onAddCustomer = { name, phone, addr, opening, onDone ->
                                vm.addCustomer(name, phone, addr, opening, onDone)
                            },
                            onCreateOrder = { cust, name, phone, addr, date, items, note, saveAsCustomer ->
                                vm.createOrder(cust, name, phone, addr, date, items, note, saveAsCustomer)
                            },
                            onUpdateOrder = { existing, cust, name, phone, addr, date, items, note ->
                                vm.updateOrder(existing, cust, name, phone, addr, date, items, note)
                            },
                            onDeleteOrder = { ord ->
                                vm.deleteOrder(ord)
                            },
                            onMarkDelivered = { ord, paidInFull ->
                                vm.markOrderDelivered(ord, paidInFull)
                            }
                        )
                    }

                    composable(Routes.PURCHASE) {
                        val products by vm.products.collectAsStateWithLifecycle()
                        val suppliers by vm.suppliers.collectAsStateWithLifecycle()
                        val purchases by vm.purchases.collectAsStateWithLifecycle()
                        PurchaseScreen(
                            products = products,
                            suppliers = suppliers,
                            purchases = purchases,
                            onBack = { navController.popBackStack() },
                            onRecordPurchase = { pid, qty, cost, sup, note ->
                                vm.recordPurchase(pid, qty, cost, sup, note)
                            }
                        )
                    }

                    composable(Routes.BUSINESS_NOTES) {
                        val notes by vm.notes.collectAsStateWithLifecycle()
                        BusinessNotesScreen(
                            notes = notes,
                            onBack = { navController.popBackStack() },
                            onAddNote = { title, content, tag, isPinned, timestamp ->
                                vm.addNote(title, content, tag, isPinned, timestamp)
                            },
                            onUpdateNote = { updated, silent, customUpdatedAt ->
                                vm.updateNote(updated, silent, customUpdatedAt)
                            },
                            onDeleteNote = { id ->
                                vm.deleteNote(id)
                            },
                            onOpenLoanStatement = { partyName ->
                                navController.navigate(Routes.loanStatement(partyName))
                            }
                        )
                    }

                    composable(
                        route = Routes.LOAN_STATEMENT,
                        arguments = listOf(
                            navArgument("partyEncoded") { type = NavType.StringType }
                        )
                    ) { backStack ->
                        val notes by vm.notes.collectAsStateWithLifecycle()
                        val encoded = backStack.arguments?.getString("partyEncoded").orEmpty()
                        val partyName = Routes.decodeLoanParty(encoded)
                        LoanStatementScreen(
                            initialPartyName = partyName,
                            notes = notes,
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onAddLoanNote = { title, content, tag, isPinned, timestamp ->
                                vm.addNote(title, content, tag, isPinned, timestamp)
                            },
                            onUpdateLoanNote = { updated, silent, customUpdatedAt ->
                                vm.updateNote(updated, silent, customUpdatedAt)
                            },
                            onDeleteLoanNote = { id ->
                                vm.deleteNote(id)
                            },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(
                        route = Routes.STAFF_ADVANCE_DETAIL,
                        arguments = listOf(
                            navArgument("staffId") { type = NavType.LongType },
                            navArgument("year") { type = NavType.IntType; defaultValue = -1 },
                            navArgument("month") { type = NavType.IntType; defaultValue = -1 }
                        )
                    ) { backStack ->
                        val staffList by vm.staffList.collectAsStateWithLifecycle()
                        val staffAdvances by vm.staffAdvances.collectAsStateWithLifecycle()
                        val staffAttendance by vm.staffAttendance.collectAsStateWithLifecycle()
                        val staffId = backStack.arguments?.getLong("staffId") ?: -1L
                        val initialYear = backStack.arguments?.getInt("year") ?: -1
                        val initialMonth = backStack.arguments?.getInt("month") ?: -1
                        val staff = staffList.firstOrNull { it.id == staffId }
                        StaffAdvanceDetailScreen(
                            staff = staff,
                            advanceList = staffAdvances,
                            attendanceList = staffAttendance,
                            initialYear = initialYear,
                            initialMonth = initialMonth,
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onAddAdvance = { sid, amt, n, ts, sheetYm -> vm.addStaffAdvance(sid, amt, n, ts, sheetYm) },
                            onUpdateAdvance = { adv -> vm.updateStaffAdvance(adv) },
                            onDeleteAdvance = { advId -> vm.deleteStaffAdvance(advId) },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(Routes.CATALOG) {
                        val products by vm.products.collectAsStateWithLifecycle()
                        val catalogTags by vm.catalogTags.collectAsStateWithLifecycle()
                        CatalogScreen(
                            products = products,
                            catalogTags = catalogTags,
                            onBack = { navController.popBackStack() },
                            onAddTag = { kind, name -> vm.addCatalogTag(kind, name) },
                            onDeleteTag = { id -> vm.deleteCatalogTag(id) }
                        )
                    }

                    composable(Routes.DELIVERED_ORDERS) {
                        val orders by vm.orders.collectAsStateWithLifecycle()
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        val products by vm.products.collectAsStateWithLifecycle()
                        val catalogTags by vm.catalogTags.collectAsStateWithLifecycle()
                        DeliveredOrdersScreen(
                            orders = orders,
                            customers = customers,
                            products = products,
                            catalogTags = catalogTags,
                            onBack = { navController.popBackStack() },
                            onUpdateOrder = { existing, cust, name, phone, addr, date, items, note ->
                                vm.updateOrder(existing, cust, name, phone, addr, date, items, note)
                            },
                            onDeleteOrder = { ord ->
                                vm.deleteOrder(ord)
                            }
                        )
                    }

                    composable(Routes.MONTHLY_ORDERS) {
                        val orders by vm.orders.collectAsStateWithLifecycle()
                        val customers by vm.customers.collectAsStateWithLifecycle()
                        MonthlyOrdersScreen(
                            orders = orders,
                            customers = customers,
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onDeleteOrders = { vm.deleteOrders(it) }
                        )
                    }

                    composable(Routes.STAFF) {
                        val staffList by vm.staffList.collectAsStateWithLifecycle()
                        val staffAttendance by vm.staffAttendance.collectAsStateWithLifecycle()
                        val staffAdvances by vm.staffAdvances.collectAsStateWithLifecycle()
                        val staffSalaryPayments by vm.staffSalaryPayments.collectAsStateWithLifecycle()
                        StaffScreen(
                            staffList = staffList,
                            attendanceList = staffAttendance,
                            advanceList = staffAdvances,
                            salaryPayments = staffSalaryPayments,
                            onBack = { navController.popBackStack() },
                            onEnsureAutoAttendance = { vm.ensureTodayAutoAttendance() },
                            onAddStaff = { n, r, p, s -> vm.addStaff(n, r, p, s) },
                            onUpdateStaff = { st -> vm.updateStaff(st) },
                            onDeleteStaff = { st -> vm.deleteStaff(st) },
                            onSetAttendance = { sid, dKey, st, rsn -> vm.setAttendance(sid, dKey, st, rsn) },
                            onOpenAdvanceReport = { sid, y, m ->
                                navController.navigate(Routes.staffAdvanceDetail(sid, y, m))
                            },
                            onMarkSalaryPaid = { sid, ym, amt ->
                                vm.markStaffSalaryPaid(sid, ym, amt)
                            }
                        )
                    }

                    composable(
                        route = Routes.PRINTER,
                        arguments = listOf(navArgument("saleId") {
                            type = NavType.LongType
                            defaultValue = -1L
                        })
                    ) { backStack ->
                        val sales by vm.sales.collectAsStateWithLifecycle()
                        val saleId = backStack.arguments?.getLong("saleId") ?: -1L
                        PrinterPreviewScreen(
                            sales = sales,
                            initialSaleId = saleId,
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(Routes.THEME_SETTINGS) {
                        ThemeCustomizationScreen(
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onToggleDarkMode = { vm.toggleDarkMode() },
                            onUpdateColors = { p, s, a, b, toast ->
                                vm.updateThemeColors(p, s, a, b, toast)
                            },
                            onUpdatePhotoConfig = { path, op, target, toast ->
                                vm.updateThemePhotoConfig(path, op, target, toast)
                            },
                            onResetDefault = { vm.resetThemeToDefault() },
                            onCompressThemePhoto = { uri -> vm.compressThemeImage(uri) },
                            onShowMessage = { vm.showToastMessage(it) }
                        )
                    }

                    composable(Routes.CALCULATOR) {
                        CalculatorScreen(
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    if (showQuickEntrySheet) {
        QuickEntryBottomSheet(
            onDismiss = { showQuickEntrySheet = false },
            onNewCustomer = { showNewPartyModal = true },
            onNewSale = { navController.navigate(Routes.POS_SALE) },
            onDueCollection = { navigateSingleTop(Routes.HISAB_PAY) },
            onNewOrder = { navController.navigate(Routes.ORDERS) }
        )
    }

    if (showNotificationsSheet) {
        val notifications by vm.notifications.collectAsStateWithLifecycle()
        NotificationsSheet(
            notifications = notifications,
            onMarkAllRead = { vm.markNotificationsRead() },
            onDismiss = { showNotificationsSheet = false }
        )
    }

    if (showNewPartyModal) {
        AddCustomerModal(
            onDismiss = { showNewPartyModal = false },
            onSave = { name, phone, address, opening ->
                vm.addCustomer(name, phone, address, opening)
                showNewPartyModal = false
            }
        )
    }
}
