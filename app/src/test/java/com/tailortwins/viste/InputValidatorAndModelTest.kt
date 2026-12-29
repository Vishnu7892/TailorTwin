package com.tailortwins.viste

import com.tailortwins.viste.data.remote.PatternRequest
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.ChatConversation
import com.tailortwins.viste.model.ChatMessage
import com.tailortwins.viste.model.DelayRecord
import com.tailortwins.viste.model.FabricCatalog
import com.tailortwins.viste.model.GarmentCatalog
import com.tailortwins.viste.model.GarmentCategory
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.StatusHistoryEntry
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.model.UserProfile
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import com.tailortwins.viste.util.LandmarkPoint
import com.tailortwins.viste.util.LocalPatternDraftGenerator
import com.tailortwins.viste.util.PoseMeasurementEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputValidatorAndModelTest {

    @Test
    fun emailValidation_acceptsValidAndRejectsInvalid() {
        assertTrue(InputValidator.isValidEmail("tailor@viste.com"))
        assertTrue(InputValidator.isValidEmail("varshini.devi@college.edu"))
        assertFalse(InputValidator.isValidEmail(""))
        assertFalse(InputValidator.isValidEmail("invalid-email"))
        assertFalse(InputValidator.isValidEmail("user@.com"))
    }

    @Test
    fun phoneValidation_handlesTenDigitsAndCountryCode() {
        assertTrue(InputValidator.isValidPhone("9876543210"))
        assertTrue(InputValidator.isValidPhone("+91 98765 43210"))
        assertEquals("9876543210", InputValidator.normalizePhone("+91-9876543210"))
        assertFalse(InputValidator.isValidPhone("12345"))
        assertFalse(InputValidator.isValidPhone("abcdefghij"))
    }

    @Test
    fun passwordValidation_checksLengthAndMatch() {
        assertTrue(InputValidator.isValidPassword("secret123"))
        assertFalse(InputValidator.isValidPassword("12345"))
        assertTrue(InputValidator.doPasswordsMatch("secret123", "secret123"))
        assertFalse(InputValidator.doPasswordsMatch("secret123", "Secret123"))
    }

    @Test
    fun billingValidation_calculatesRemainingAndChecksAdvance() {
        assertEquals(700.0, InputValidator.calculateRemainingBalance(1500.0, 800.0), 0.001)
        assertEquals(0.0, InputValidator.calculateRemainingBalance(1000.0, 1200.0), 0.001)
        assertTrue(InputValidator.isAdvanceValid(1500.0, 500.0))
        assertFalse(InputValidator.isAdvanceValid(1500.0, 1600.0))
        assertFalse(InputValidator.isAdvanceValid(1500.0, -50.0))
    }

    @Test
    fun measurementValidation_adaptsLimitsByUnit() {
        assertTrue(InputValidator.isValidMeasurementValue(36.5, BodyMeasurement.UNIT_INCHES))
        assertFalse(InputValidator.isValidMeasurementValue(150.0, BodyMeasurement.UNIT_INCHES))
        assertTrue(InputValidator.isValidMeasurementValue(150.0, BodyMeasurement.UNIT_CM))
        assertFalse(InputValidator.isValidMeasurementValue(0.0, BodyMeasurement.UNIT_CM))
    }

    @Test
    fun garmentCategory_adaptsFieldsPerGarment() {
        val blouseKeys = GarmentCategory.BLOUSE.fields.map { it.key }
        val salwarKeys = GarmentCategory.SALWAR_CHURIDAR.fields.map { it.key }

        assertTrue("blouseLength" in blouseKeys)
        assertFalse("inseam" in blouseKeys)
        assertTrue("topLength" in salwarKeys)
        assertTrue("bottomLength" in salwarKeys)
        assertTrue("inseam" in salwarKeys)

        val shirtKeys = GarmentCategory.SHIRT.fields.map { it.key }
        val trouserKeys = GarmentCategory.TROUSERS.fields.map { it.key }
        assertTrue("cuff" in shirtKeys && "thigh" !in shirtKeys)
        assertTrue("thigh" in trouserKeys && "outseam" in trouserKeys && "blouseLength" !in trouserKeys)
    }

    @Test
    fun unitConversion_convertsInchesAndCentimeters() {
        val cm = FormatUtils.convertValue(10.0, BodyMeasurement.UNIT_INCHES, BodyMeasurement.UNIT_CM)
        assertEquals(25.4, cm, 0.1)
        val inches = FormatUtils.convertValue(25.4, BodyMeasurement.UNIT_CM, BodyMeasurement.UNIT_INCHES)
        assertEquals(10.0, inches, 0.1)
    }

    @Test
    fun poseEstimator_extractsMeasurementsFromFullBodyLandmarks() {
        val (measurements, confidence, fullBody) = PoseMeasurementEstimator.estimateFromLandmarkPoints(
            userHeightCm = 165.0,
            nose = LandmarkPoint(290f, 100f, 0.95f),
            leftShoulder = LandmarkPoint(365f, 200f, 0.95f),
            rightShoulder = LandmarkPoint(215f, 200f, 0.95f),
            leftElbow = LandmarkPoint(385f, 295f, 0.9f),
            rightElbow = LandmarkPoint(195f, 295f, 0.9f),
            leftWrist = LandmarkPoint(390f, 385f, 0.9f),
            rightWrist = LandmarkPoint(190f, 385f, 0.9f),
            leftHip = LandmarkPoint(345f, 370f, 0.92f),
            rightHip = LandmarkPoint(235f, 370f, 0.92f),
            leftKnee = LandmarkPoint(340f, 520f, 0.9f),
            rightKnee = LandmarkPoint(240f, 520f, 0.9f),
            leftAnkle = LandmarkPoint(340f, 670f, 0.92f),
            rightAnkle = LandmarkPoint(240f, 670f, 0.92f),
            leftHeel = LandmarkPoint(340f, 685f, 0.9f),
            rightHeel = LandmarkPoint(240f, 685f, 0.9f)
        )

        assertTrue(fullBody)
        assertTrue(confidence >= 0.85)
        assertTrue((measurements["bust"] ?: 0.0) in 75.0..125.0)
        assertTrue((measurements["waist"] ?: 0.0) in 60.0..110.0)
        assertTrue((measurements["hip"] ?: 0.0) in 80.0..130.0)
        assertTrue((measurements["shoulder"] ?: 0.0) in 30.0..50.0)
        assertTrue((measurements["sleeveLength"] ?: 0.0) in 40.0..70.0)
    }

    @Test
    fun localPatternGenerator_computesDimensionsAndFabricMetres() {
        val draft = LocalPatternDraftGenerator.calculateDraft(
            PatternRequest(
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

        assertEquals("blouse", draft.garment)
        assertEquals(23.5, draft.bustWidthCm, 0.01)
        assertEquals(1.2, draft.fabricMetres, 0.01)
        assertTrue(draft.garmentLengthCm > 30.0)
    }

    @Test
    fun userRoleAndOrderEmail_distinguishCustomerFromTailor() {
        val customer = UserProfile(uid = "u1", fullName = "Meera", role = "Customer")
        val tailor = UserProfile(uid = "u2", fullName = "Studio", role = UserProfile.ROLE_TAILOR)
        val admin = UserProfile(uid = "u3", fullName = "Admin", role = UserProfile.ROLE_ADMIN)

        assertTrue(customer.isCustomer())
        assertFalse(tailor.isCustomer())
        assertFalse(admin.isCustomer())
        assertTrue(admin.isAdmin())

        val order = TailoringOrder(
            orderId = "ord_1",
            customerName = "Meera",
            customerEmail = "meera@example.com",
            totalAmount = 1200.0
        )
        assertEquals("meera@example.com", order.toMap()["customerEmail"])
    }

    @Test
    fun garmentAndFabricCatalogs_coverAllMarketplaceCategories() {
        assertTrue(GarmentCatalog.items.size >= 40)
        assertTrue(GarmentCatalog.items.any { it.section == "Men" && it.name.contains("Formal") })
        assertTrue(GarmentCatalog.items.any { it.section == "Women" && it.name.contains("Saree Blouse") })
        assertTrue(GarmentCatalog.items.any { it.section == "Children" && it.name.contains("Uniform") })
        assertTrue(GarmentCatalog.items.any { it.section == "Other" && it.name.contains("Custom") })
        assertTrue(GarmentCatalog.filter("All", "bridal").isNotEmpty())

        assertTrue(FabricCatalog.fabrics.size >= 17)
        assertTrue(FabricCatalog.fabrics.any { it.name == "Silk" })
        assertTrue(FabricCatalog.fabrics.any { it.name == "Cotton Silk" })
    }

    @Test
    fun poseEstimator_sideViewDepthCalibratesCircumferences() {
        val (noSide, _, fullBodyDefault) = PoseMeasurementEstimator.estimateFromLandmarkPoints(
            userHeightCm = 168.0,
            nose = LandmarkPoint(300f, 100f, 0.95f),
            leftShoulder = LandmarkPoint(375f, 200f, 0.95f),
            rightShoulder = LandmarkPoint(225f, 200f, 0.95f),
            leftElbow = LandmarkPoint(390f, 295f, 0.9f),
            rightElbow = LandmarkPoint(210f, 295f, 0.9f),
            leftWrist = LandmarkPoint(395f, 385f, 0.9f),
            rightWrist = LandmarkPoint(205f, 385f, 0.9f),
            leftHip = LandmarkPoint(355f, 375f, 0.92f),
            rightHip = LandmarkPoint(245f, 375f, 0.92f),
            leftKnee = LandmarkPoint(350f, 520f, 0.9f),
            rightKnee = LandmarkPoint(250f, 520f, 0.9f),
            leftAnkle = LandmarkPoint(350f, 675f, 0.92f),
            rightAnkle = LandmarkPoint(250f, 675f, 0.92f),
            leftHeel = LandmarkPoint(350f, 690f, 0.9f),
            rightHeel = LandmarkPoint(250f, 690f, 0.9f)
        )
        val (withSide, _, fullBodySide) = PoseMeasurementEstimator.estimateFromLandmarkPoints(
            userHeightCm = 168.0,
            nose = LandmarkPoint(300f, 100f, 0.95f),
            leftShoulder = LandmarkPoint(375f, 200f, 0.95f),
            rightShoulder = LandmarkPoint(225f, 200f, 0.95f),
            leftElbow = LandmarkPoint(390f, 295f, 0.9f),
            rightElbow = LandmarkPoint(210f, 295f, 0.9f),
            leftWrist = LandmarkPoint(395f, 385f, 0.9f),
            rightWrist = LandmarkPoint(205f, 385f, 0.9f),
            leftHip = LandmarkPoint(355f, 375f, 0.92f),
            rightHip = LandmarkPoint(245f, 375f, 0.92f),
            leftKnee = LandmarkPoint(350f, 520f, 0.9f),
            rightKnee = LandmarkPoint(250f, 520f, 0.9f),
            leftAnkle = LandmarkPoint(350f, 675f, 0.92f),
            rightAnkle = LandmarkPoint(250f, 675f, 0.92f),
            leftHeel = LandmarkPoint(350f, 690f, 0.9f),
            rightHeel = LandmarkPoint(250f, 690f, 0.9f),
            sideDepthChestRatio = 0.84,
            sideDepthWaistRatio = 0.82,
            sideDepthHipRatio = 0.80
        )
        assertTrue(fullBodyDefault && fullBodySide)
        assertTrue((withSide["waist"] ?: 0.0) > (noSide["waist"] ?: 0.0))
        assertTrue((withSide["bust"] ?: 0.0) > (noSide["bust"] ?: 0.0))
        assertTrue((withSide["shoulderBreadth"] ?: 0.0) > 20.0)
        assertTrue((withSide["bicep"] ?: 0.0) > 15.0)
        assertTrue((withSide["forearm"] ?: 0.0) > 12.0)
        assertTrue((withSide["calf"] ?: 0.0) > 18.0)
        assertTrue((withSide["legLength"] ?: 0.0) > 40.0)
    }

    @Test
    fun orderLifecycle_supportsOpenToDeliveredAndStatusHistory() {
        val stages = OrderStatus.productionStages().map { it.label }
        assertEquals(
            listOf(
                "OPEN",
                "ACCEPTED",
                "MEASUREMENT CONFIRMED",
                "CUTTING",
                "STITCHING",
                "READY",
                "OUT FOR DELIVERY",
                "DELIVERED"
            ),
            stages
        )
        val order = TailoringOrder(
            orderId = "ord_open_1",
            customerId = "cust_uid_1",
            assignedTailorId = "",
            status = OrderStatus.OPEN.label,
            statusHistory = listOf(
                StatusHistoryEntry("", OrderStatus.OPEN.label, "cust_uid_1", "customer", 1000L, "Posted")
            )
        )
        val map = order.toMap()
        assertEquals("OPEN", map["status"])
        assertEquals("", map["assignedTailorId"])
        assertEquals("cust_uid_1", map["customerUid"])
        assertEquals(10, OrderStatus.timeline10Steps().size)

        val delay = DelayRecord(
            previousDeliveryDate = 1000L,
            revisedDeliveryDate = 2000L,
            reason = "Special hand embroidery work",
            updatedByUid = "tail1"
        )
        assertEquals(2000L, delay.toMap()["revisedDeliveryDate"])
    }

    @Test
    fun chatConversationAndMessageTicks_trackUnreadAndReadStates() {
        val conv = ChatConversation(
            conversationId = "cust1_tail1_ord1",
            customerId = "cust1",
            tailorId = "tail1",
            participants = listOf("cust1", "tail1"),
            unreadCounts = mapOf("cust1" to 0, "tail1" to 3)
        )
        assertEquals(3, conv.unreadFor("tail1"))
        assertEquals(0, conv.unreadFor("cust1"))

        val msg = ChatMessage(
            messageId = "m1",
            conversationId = conv.conversationId,
            senderId = "cust1",
            receiverId = "tail1",
            text = "Please adjust sleeve length",
            messageStatus = ChatMessage.STATUS_SENT
        )
        assertEquals("SENT", msg.messageStatus)
        assertEquals("DELIVERED", ChatMessage.STATUS_DELIVERED)
        assertEquals("READ", ChatMessage.STATUS_READ)
    }

    @Test
    fun garmentTemplates_includeBlazerAndHeightSpecificMeasurements() {
        val blazerKeys = GarmentCategory.BLAZER.fields.map { it.key }
        assertTrue(blazerKeys.contains("backWidth"))
        assertTrue(blazerKeys.contains("armhole"))
        assertFalse(InputValidator.isValidMeasurementValue(0.0, "cm"))
        assertTrue(InputValidator.isValidMeasurementValue(175.0, "cm"))

        val (shortRes, _, _) = PoseMeasurementEstimator.estimateFromLandmarkPoints(
            userHeightCm = 152.0,
            nose = LandmarkPoint(300f, 100f, 0.95f),
            leftShoulder = LandmarkPoint(375f, 200f, 0.95f),
            rightShoulder = LandmarkPoint(225f, 200f, 0.95f),
            leftElbow = LandmarkPoint(390f, 295f, 0.9f),
            rightElbow = LandmarkPoint(210f, 295f, 0.9f),
            leftWrist = LandmarkPoint(395f, 385f, 0.9f),
            rightWrist = LandmarkPoint(205f, 385f, 0.9f),
            leftHip = LandmarkPoint(355f, 375f, 0.92f),
            rightHip = LandmarkPoint(245f, 375f, 0.92f),
            leftKnee = LandmarkPoint(350f, 520f, 0.9f),
            rightKnee = LandmarkPoint(250f, 520f, 0.9f),
            leftAnkle = LandmarkPoint(350f, 675f, 0.92f),
            rightAnkle = LandmarkPoint(250f, 675f, 0.92f),
            leftHeel = LandmarkPoint(350f, 690f, 0.9f),
            rightHeel = LandmarkPoint(250f, 690f, 0.9f)
        )
        val (tallRes, _, _) = PoseMeasurementEstimator.estimateFromLandmarkPoints(
            userHeightCm = 186.0,
            nose = LandmarkPoint(300f, 100f, 0.95f),
            leftShoulder = LandmarkPoint(375f, 200f, 0.95f),
            rightShoulder = LandmarkPoint(225f, 200f, 0.95f),
            leftElbow = LandmarkPoint(390f, 295f, 0.9f),
            rightElbow = LandmarkPoint(210f, 295f, 0.9f),
            leftWrist = LandmarkPoint(395f, 385f, 0.9f),
            rightWrist = LandmarkPoint(205f, 385f, 0.9f),
            leftHip = LandmarkPoint(355f, 375f, 0.92f),
            rightHip = LandmarkPoint(245f, 375f, 0.92f),
            leftKnee = LandmarkPoint(350f, 520f, 0.9f),
            rightKnee = LandmarkPoint(250f, 520f, 0.9f),
            leftAnkle = LandmarkPoint(350f, 675f, 0.92f),
            rightAnkle = LandmarkPoint(250f, 675f, 0.92f),
            leftHeel = LandmarkPoint(350f, 690f, 0.9f),
            rightHeel = LandmarkPoint(250f, 690f, 0.9f)
        )
        assertTrue((tallRes["bust"] ?: 0.0) > (shortRes["bust"] ?: 0.0) + 10.0)
        assertTrue((tallRes["sleeveLength"] ?: 0.0) > (shortRes["sleeveLength"] ?: 0.0) + 5.0)
    }
}
