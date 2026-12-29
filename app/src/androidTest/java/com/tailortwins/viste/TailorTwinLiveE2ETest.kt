package com.tailortwins.viste

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.tailortwins.viste.data.remote.PatternRequest
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.data.repository.MeasurementRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.model.DeliveryStatus
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.PaymentRecord
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.model.UserProfile
import com.tailortwins.viste.ui.auth.LoginActivity
import com.tailortwins.viste.ui.admin.AdminDashboardActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.ui.dashboard.CustomerDashboardActivity
import com.tailortwins.viste.ui.dashboard.TailorStudioDashboardActivity
import com.tailortwins.viste.ui.marketplace.ConversationsActivity
import com.tailortwins.viste.ui.marketplace.CreateMarketplaceOrderActivity
import com.tailortwins.viste.ui.marketplace.FindTailorsActivity
import com.tailortwins.viste.ui.marketplace.GarmentCategoriesActivity
import com.tailortwins.viste.ui.measurement.CameraScanActivity
import com.tailortwins.viste.ui.order.OrderTrackingActivity
import com.tailortwins.viste.ui.pattern.PatternBlueprintView
import com.tailortwins.viste.ui.pattern.PatternStudioActivity
import com.tailortwins.viste.ui.studio.InventoryActivity
import com.tailortwins.viste.ui.studio.PaymentsLedgerActivity
import com.tailortwins.viste.ui.studio.ReportsAnalyticsActivity
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.FirebaseProvider
import com.tailortwins.viste.util.LocalPatternDraftGenerator
import com.tailortwins.viste.util.PdfDocumentHelper
import com.tailortwins.viste.util.RoleRouter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TailorTwinLiveE2ETest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun loginScreen_hidesFirebaseWarning_andShowsAuthControls() {
        assertTrue(FirebaseProvider.isConfigured(context))
        assertEquals("viste-app-d0bd0", FirebaseApp.getInstance().options.projectId)

        ActivityScenario.launch(LoginActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val warning = activity.findViewById<android.view.View>(R.id.cardFirebaseWarning)
                val customerTab = activity.findViewById<android.view.View>(R.id.cardLoginCustomer)
                val tailorTab = activity.findViewById<android.view.View>(R.id.cardLoginTailor)
                val btnLogin = activity.findViewById<android.view.View>(R.id.btnLogin)
                val tvCreate = activity.findViewById<android.view.View>(R.id.tvCreateAccount)
                assertEquals(android.view.View.GONE, warning.visibility)
                assertEquals(android.view.View.VISIBLE, customerTab.visibility)
                assertEquals(android.view.View.VISIBLE, tailorTab.visibility)
                assertEquals(android.view.View.VISIBLE, btnLogin.visibility)
                assertEquals(android.view.View.VISIBLE, tvCreate.visibility)
            }
        }
    }

    @Test
    fun patternStudio_generatesPdfAndBlueprintFromMeasurements() {
        val pdfFile = LocalPatternDraftGenerator.generatePatternPdfFile(
            context = context,
            request = PatternRequest(
                garment = "blouse",
                height = 162.0,
                bust = 92.0,
                waist = 76.0,
                hip = 98.0,
                shoulder = 38.0,
                sleeve = 28.0,
                armhole = 40.0,
                neck = 36.0,
                upperArm = 30.0
            )
        )
        assertTrue(pdfFile.exists() && pdfFile.length() > 1000L)
        pdfFile.delete()

        val intent = android.content.Intent(context, PatternStudioActivity::class.java).apply {
            putExtra(
                PatternStudioActivity.EXTRA_MEASUREMENT,
                BodyMeasurement(
                    garmentType = "Kurta & Pyjama",
                    unit = BodyMeasurement.UNIT_CM,
                    fields = mapOf(
                        "height" to 168.0,
                        "bust" to 96.0,
                        "waist" to 80.0,
                        "hip" to 102.0,
                        "shoulder" to 40.0,
                        "sleeveLength" to 56.0
                    )
                )
            )
        }
        ActivityScenario.launch<PatternStudioActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val blueprint = activity.findViewById<PatternBlueprintView>(R.id.patternBlueprintView)
                assertEquals(android.view.View.VISIBLE, blueprint.visibility)
            }
        }
    }

    @Test
    fun cameraScanActivity_opensCleanlyWithCameraPermission() {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${context.packageName} android.permission.CAMERA")
            .close()

        val intent = android.content.Intent(context, CameraScanActivity::class.java).apply {
            putExtra(CameraScanActivity.EXTRA_RETURN_RESULT, true)
        }
        ActivityScenario.launch<CameraScanActivity>(intent).use { scenario ->
            Thread.sleep(1500)
            scenario.onActivity { activity ->
                val btnCapture = activity.findViewById<android.view.View>(R.id.btnCapture)
                val btnGallery = activity.findViewById<android.view.View>(R.id.btnPickGallery)
                assertEquals(android.view.View.VISIBLE, btnCapture.visibility)
                assertEquals(android.view.View.VISIBLE, btnGallery.visibility)
                assertTrue(btnCapture.isEnabled)
            }
        }
    }

    @Test
    fun fullFirebaseCrudFlow_authCustomersMeasurementsOrdersAndDelivery_succeeds() = runBlocking {
        val authRepo = AuthRepository(context)
        val customerRepo = CustomerRepository(context)
        val measurementRepo = MeasurementRepository(context)
        val orderRepo = OrderRepository(context)

        val unique = System.currentTimeMillis()
        val email = "e2e_$unique@tailortwin.test"
        val password = "TestPass#$unique"

        var createdCustomerId: String? = null
        var createdMeasurementId: String? = null
        var createdOrderId: String? = null
        var createdUid: String? = null

        try {
            // 1. Register & Login
            val regRes = authRepo.register(
                fullName = "E2E Tailor",
                email = email,
                phone = "9876543210",
                password = password,
                role = UserProfile.ROLE_TAILOR
            )
            assertTrue("Register failed: ${regRes.exceptionOrNull()}", regRes.isSuccess)
            createdUid = regRes.getOrThrow().uid

            authRepo.logout()
            val loginRes = authRepo.login(email, password)
            assertTrue("Login failed: ${loginRes.exceptionOrNull()}", loginRes.isSuccess)
            assertEquals("E2E Tailor", loginRes.getOrThrow().fullName)

            // 2. Customer Create, Read, Update
            val custRes = customerRepo.saveCustomer(
                Customer(
                    fullName = "Ananya E2E",
                    phone = "9123456789",
                    email = "ananya_$unique@example.com",
                    address = "MG Road, Bengaluru"
                )
            )
            assertTrue("Save customer failed: ${custRes.exceptionOrNull()}", custRes.isSuccess)
            val savedCust = custRes.getOrThrow()
            createdCustomerId = savedCust.customerId

            val editCustRes = customerRepo.saveCustomer(savedCust.copy(address = "Indiranagar, Bengaluru"))
            assertTrue("Edit customer failed: ${editCustRes.exceptionOrNull()}", editCustRes.isSuccess)
            assertEquals("Indiranagar, Bengaluru", customerRepo.getCustomerById(savedCust.customerId).getOrThrow().address)

            val allCustomers = customerRepo.getCustomers().getOrThrow()
            assertTrue(allCustomers.any { it.customerId == savedCust.customerId })

            // 3. Measurement Create & Retrieve
            val measRes = measurementRepo.saveMeasurement(
                BodyMeasurement(
                    customerId = savedCust.customerId,
                    customerName = savedCust.fullName,
                    garmentType = "Blouse",
                    unit = BodyMeasurement.UNIT_INCHES,
                    fields = mapOf("bust" to 36.0, "waist" to 30.0, "blouseLength" to 14.5),
                    customFields = mapOf("Dart Point" to 10.0)
                )
            )
            assertTrue("Save measurement failed: ${measRes.exceptionOrNull()}", measRes.isSuccess)
            val savedMeas = measRes.getOrThrow()
            createdMeasurementId = savedMeas.measurementId

            val custMeasurements = measurementRepo.getMeasurements(savedCust.customerId).getOrThrow()
            assertTrue(custMeasurements.any { it.measurementId == savedMeas.measurementId })

            // 4. Order Create, Update Status & Delivery, Record Payment, Dashboard Stats
            val orderRes = orderRepo.saveOrder(
                TailoringOrder(
                    customerId = savedCust.customerId,
                    customerName = savedCust.fullName,
                    customerPhone = savedCust.phone,
                    customerEmail = savedCust.email,
                    garmentType = "Blouse",
                    fabricDetails = "Silk Brocade 1m",
                    designRequirements = "Boat neck, elbow sleeve",
                    measurementId = savedMeas.measurementId,
                    measurementsSummary = savedMeas.toSummaryString(),
                    measurementSnapshot = savedMeas.fields,
                    deliveryAddress = savedCust.address,
                    totalAmount = 1500.0,
                    advanceAmount = 500.0
                )
            )
            assertTrue("Save order failed: ${orderRes.exceptionOrNull()}", orderRes.isSuccess)
            val savedOrder = orderRes.getOrThrow()
            createdOrderId = savedOrder.orderId
            assertEquals(1000.0, savedOrder.remainingAmount, 0.01)

            val trackRes = orderRepo.updateOrderStatusAndDelivery(
                orderId = savedOrder.orderId,
                newStatus = OrderStatus.IN_PROGRESS.label,
                newDeliveryStatus = DeliveryStatus.PACKED.label,
                deliveryNotes = "Stitching in progress"
            )
            assertTrue("Update tracking failed: ${trackRes.exceptionOrNull()}", trackRes.isSuccess)
            assertEquals(OrderStatus.IN_PROGRESS.label, trackRes.getOrThrow().status)

            val payRes = orderRepo.recordPayment(savedOrder.orderId, 500.0, "UPI", "Second installment")
            assertTrue("Record payment failed: ${payRes.exceptionOrNull()}", payRes.isSuccess)
            assertEquals(500.0, payRes.getOrThrow().remainingAmount, 0.01)

            val payments = orderRepo.getPaymentsForOrder(savedOrder.orderId).getOrThrow()
            assertEquals(2, payments.size)

            val stats = orderRepo.getDashboardStats().getOrThrow()
            assertTrue(stats.totalCustomers >= 1)
            assertTrue(stats.totalOrders >= 1)
            assertTrue(stats.inProgressOrders >= 1)
        } finally {
            // Clean up test data and temporary E2E auth account
            createdOrderId?.let { orderId ->
                runCatching {
                    val db = FirebaseFirestore.getInstance()
                    val pays = db.collection("payments").whereEqualTo("orderId", orderId).get().await()
                    pays.documents.forEach { it.reference.delete().await() }
                    orderRepo.deleteOrder(orderId)
                }
            }
            createdMeasurementId?.let { runCatching { measurementRepo.deleteMeasurement(it) } }
            createdCustomerId?.let { runCatching { customerRepo.deleteCustomer(it) } }
            createdUid?.let { uid ->
                runCatching { FirebaseFirestore.getInstance().collection("users").document(uid).delete().await() }
            }
            runCatching { FirebaseAuth.getInstance().currentUser?.delete()?.await() }
            authRepo.logout()
        }
    }

    @Test
    fun roleRouter_andDashboards_separateCustomerFromTailor() {
        val tailor = UserProfile(uid = "t1", fullName = "Studio Tailor", role = UserProfile.ROLE_TAILOR)
        val customer = UserProfile(uid = "c1", fullName = "Priya Customer", role = UserProfile.ROLE_CUSTOMER)
        val admin = UserProfile(uid = "a1", fullName = "Platform Admin", role = UserProfile.ROLE_ADMIN)

        val tailorIntent = RoleRouter.dashboardIntent(context, tailor)
        val customerIntent = RoleRouter.dashboardIntent(context, customer)
        val adminIntent = RoleRouter.dashboardIntent(context, admin)

        assertEquals(TailorStudioDashboardActivity::class.java.name, tailorIntent.component?.className)
        assertEquals(CustomerDashboardActivity::class.java.name, customerIntent.component?.className)
        assertEquals(AdminDashboardActivity::class.java.name, adminIntent.component?.className)

        ActivityScenario.launch(TailorStudioDashboardActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val bottomNav = activity.findViewById<android.view.View>(R.id.bottomNav)
                val statRevenue = activity.findViewById<android.view.View>(R.id.tvStatTotalRevenue)
                assertEquals(android.view.View.VISIBLE, bottomNav.visibility)
                assertEquals(android.view.View.VISIBLE, statRevenue.visibility)
            }
        }

        ActivityScenario.launch(InventoryActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.fabAddStock).visibility)
            }
        }
        ActivityScenario.launch(PaymentsLedgerActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.tvPayTotalRevenue).visibility)
            }
        }
        ActivityScenario.launch(ReportsAnalyticsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.btnExportReportPdf).visibility)
            }
        }

        ActivityScenario.launch(CustomerDashboardActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val scanCard = activity.findViewById<android.view.View>(R.id.cardCustomerCameraScan)
                val billsCard = activity.findViewById<android.view.View>(R.id.cardDownloadMyBills)
                assertEquals(android.view.View.VISIBLE, scanCard.visibility)
                assertEquals(android.view.View.VISIBLE, billsCard.visibility)
            }
        }

        ActivityScenario.launch(GarmentCategoriesActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.rvGarmentCatalog).visibility)
            }
        }

        ActivityScenario.launch(FindTailorsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.rvTailors).visibility)
            }
        }

        ActivityScenario.launch(CreateMarketplaceOrderActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.btnSubmitMarketplaceOrder).visibility)
            }
        }

        ActivityScenario.launch(AdminDashboardActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.rvAdminList).visibility)
            }
        }

        ActivityScenario.launch(ConversationsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.rvConversations).visibility)
            }
        }

        ActivityScenario.launch(OrderTrackingActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.containerTimelineSteps).visibility)
            }
        }
    }

    @Test
    fun billAndStatusPdfs_downloadToStorageAndOpenInPdfViewer() {
        val sampleOrder = TailoringOrder(
            orderId = "ORD_PDF_TEST_01",
            customerId = "cust_1",
            customerName = "Kavya Sharma",
            customerPhone = "9876543210",
            customerEmail = "kavya@example.com",
            garmentType = "Designer Blouse",
            fabricDetails = "Kanjivaram Silk",
            deliveryAddress = "MG Road, Bengaluru",
            totalAmount = 2200.0,
            advanceAmount = 1000.0,
            remainingAmount = 1200.0,
            status = OrderStatus.IN_PROGRESS.label,
            deliveryStatus = DeliveryStatus.PACKED.label
        )
        val samplePayments = listOf(
            PaymentRecord(
                paymentId = "pay_1",
                orderId = sampleOrder.orderId,
                amount = 1000.0,
                paymentMethod = "UPI"
            )
        )

        val billFile = BillPdfGenerator.generateOrderBillPdf(context, sampleOrder, samplePayments)
        val savedBill = runBlocking { PdfDocumentHelper.savePdfToDownloads(context, billFile, billFile.name) }
        assertTrue(savedBill.internalFile.exists() && savedBill.internalFile.length() > 1000L)
        assertTrue(savedBill.publicDisplayPath.contains("TailorTwin"))

        val allBillsFile = BillPdfGenerator.generateAllStatusBillsPdf(context, listOf(sampleOrder))
        val savedAllBills = runBlocking { PdfDocumentHelper.savePdfToDownloads(context, allBillsFile, allBillsFile.name) }
        assertTrue(savedAllBills.internalFile.exists() && savedAllBills.internalFile.length() > 1000L)

        val measReportFile = BillPdfGenerator.generateMeasurementReportPdf(context, sampleOrder)
        assertTrue(measReportFile.exists() && measReportFile.length() > 1000L)

        val finalInvoiceFile = BillPdfGenerator.generateFinalInvoicePdf(context, sampleOrder, samplePayments)
        assertTrue(finalInvoiceFile.exists() && finalInvoiceFile.length() > 1000L)

        val pendingBalFile = BillPdfGenerator.generatePendingBalanceStatementPdf(context, sampleOrder, samplePayments)
        assertTrue(pendingBalFile.exists() && pendingBalFile.length() > 1000L)

        val viewerIntent = PdfViewerActivity.createIntent(
            context = context,
            internalFile = savedAllBills.internalFile,
            publicDisplayPath = savedAllBills.publicDisplayPath,
            title = "All Status Bills PDF"
        )
        ActivityScenario.launch<PdfViewerActivity>(viewerIntent).use { scenario ->
            scenario.onActivity { activity ->
                val banner = activity.findViewById<android.widget.TextView>(R.id.tvSavedLocation)
                assertTrue(banner.text.toString().contains("Downloaded:"))
            }
        }
    }
}
