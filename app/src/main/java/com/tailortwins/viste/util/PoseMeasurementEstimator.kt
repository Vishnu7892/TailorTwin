package com.tailortwins.viste.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sqrt

data class PoseEstimationResult(
    val measurementsCm: Map<String, Double>,
    val confidence: Double,
    val fullBodyDetected: Boolean,
    val sideViewCalibrated: Boolean = false,
    val captureMode: String = "Front Only (AI Estimate)",
    val warnings: List<String> = emptyList(),
    val summaryMessage: String,
    val annotatedBitmap: Bitmap,
    val confidenceValues: Map<String, Double> = emptyMap(),
    val errorRangesCm: Map<String, Double> = emptyMap(),
    val modelVersion: String = "ondevice-pose-depth-v1"
)

data class LandmarkPoint(
    val x: Float,
    val y: Float,
    val likelihood: Float = 1.0f
)

object PoseMeasurementEstimator {

    suspend fun estimateFromImageUri(
        context: Context,
        imageUri: Uri,
        userHeightCm: Double
    ): Result<PoseEstimationResult> = estimateFromFrontAndSideUris(
        context = context,
        frontUri = imageUri,
        sideUri = null,
        userHeightCm = userHeightCm
    )

    suspend fun estimateFromFrontAndSideUris(
        context: Context,
        frontUri: Uri,
        sideUri: Uri?,
        userHeightCm: Double
    ): Result<PoseEstimationResult> = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeOrientedBitmap(context, frontUri, maxDimension = 1280)
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to read front image."))

            val qualityWarnings = validateImageQuality(bitmap, "Front photo").toMutableList()

            val options = AccuratePoseDetectorOptions.Builder()
                .setDetectorMode(AccuratePoseDetectorOptions.SINGLE_IMAGE_MODE)
                .build()

            val detector = PoseDetection.getClient(options)
            val pose: Pose
            var sideDepthChestRatio: Double? = null
            var sideDepthWaistRatio: Double? = null
            var sideDepthHipRatio: Double? = null
            var sideCalibrated = false

            try {
                pose = detector.process(InputImage.fromBitmap(bitmap, 0)).await()

                if (sideUri != null) {
                    val sideBmp = decodeOrientedBitmap(context, sideUri, maxDimension = 1280)
                    if (sideBmp != null) {
                        qualityWarnings.addAll(validateImageQuality(sideBmp, "Side photo"))
                        val sidePose = runCatching {
                            detector.process(InputImage.fromBitmap(sideBmp, 0)).await()
                        }.getOrNull()
                        if (sidePose != null && sidePose.allPoseLandmarks.isNotEmpty()) {
                            val sideRatios = estimateSideDepthRatios(sideBmp, sidePose)
                            if (sideRatios != null) {
                                sideDepthChestRatio = sideRatios.first
                                sideDepthWaistRatio = sideRatios.second
                                sideDepthHipRatio = sideRatios.third
                                sideCalibrated = true
                            } else {
                                qualityWarnings.add("Side profile silhouette could not be calibrated clearly; used anthropometric depth ratio.")
                            }
                        } else {
                            qualityWarnings.add("No person detected clearly in side photo; used front-view proportion fallback.")
                        }
                    }
                } else {
                    qualityWarnings.add("Single front-view estimate only: circumferences are estimates. Capture side view or verify with tape.")
                }
            } finally {
                detector.close()
            }

            if (pose.allPoseLandmarks.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No person detected in photo. Stand straight facing the camera in good lighting.")
                )
            }

            val leftShoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER)
            val rightShoulder = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER)
            if (leftShoulder == null || rightShoulder == null ||
                leftShoulder.inFrameLikelihood < 0.35f || rightShoulder.inFrameLikelihood < 0.35f
            ) {
                return@withContext Result.failure(
                    IllegalStateException("Shoulders could not be clearly detected. Ensure upper body is clearly visible facing the camera.")
                )
            }

            val shoulderSlope = abs(leftShoulder.position.y - rightShoulder.position.y) /
                abs(leftShoulder.position.x - rightShoulder.position.x).coerceAtLeast(1f)
            if (shoulderSlope > 0.18f) {
                qualityWarnings.add("Body posture appears tilted; stand level facing camera for higher accuracy.")
            }

            fun toPoint(lm: PoseLandmark?): LandmarkPoint? {
                if (lm == null || lm.inFrameLikelihood < 0.3f) return null
                return LandmarkPoint(lm.position.x, lm.position.y, lm.inFrameLikelihood)
            }

            val computed = estimateFromLandmarkPoints(
                userHeightCm = userHeightCm,
                nose = toPoint(pose.getPoseLandmark(PoseLandmark.NOSE)),
                leftShoulder = toPoint(leftShoulder)!!,
                rightShoulder = toPoint(rightShoulder)!!,
                leftElbow = toPoint(pose.getPoseLandmark(PoseLandmark.LEFT_ELBOW)),
                rightElbow = toPoint(pose.getPoseLandmark(PoseLandmark.RIGHT_ELBOW)),
                leftWrist = toPoint(pose.getPoseLandmark(PoseLandmark.LEFT_WRIST)),
                rightWrist = toPoint(pose.getPoseLandmark(PoseLandmark.RIGHT_WRIST)),
                leftHip = toPoint(pose.getPoseLandmark(PoseLandmark.LEFT_HIP)),
                rightHip = toPoint(pose.getPoseLandmark(PoseLandmark.RIGHT_HIP)),
                leftKnee = toPoint(pose.getPoseLandmark(PoseLandmark.LEFT_KNEE)),
                rightKnee = toPoint(pose.getPoseLandmark(PoseLandmark.RIGHT_KNEE)),
                leftAnkle = toPoint(pose.getPoseLandmark(PoseLandmark.LEFT_ANKLE)),
                rightAnkle = toPoint(pose.getPoseLandmark(PoseLandmark.RIGHT_ANKLE)),
                leftHeel = toPoint(pose.getPoseLandmark(PoseLandmark.LEFT_HEEL)),
                rightHeel = toPoint(pose.getPoseLandmark(PoseLandmark.RIGHT_HEEL)),
                sideDepthChestRatio = sideDepthChestRatio,
                sideDepthWaistRatio = sideDepthWaistRatio,
                sideDepthHipRatio = sideDepthHipRatio
            )

            var finalMeasurements = computed.first.toMutableMap()
            var finalConfidence = if (sideCalibrated) {
                (computed.second + 0.06).coerceAtMost(0.94)
            } else {
                (computed.second * 0.88).coerceIn(0.42, 0.80)
            }
            if (!computed.third) {
                qualityWarnings.add("Full body (head-to-ankles) not visible; lower-body & length values are height-proportioned estimates.")
            }

            // Default grounded error bounds for offline on-device geometry estimator
            val defaultFactor = if (sideCalibrated) 1.0 else 1.45
            val finalErrors = linkedMapOf(
                "chest" to round1(3.8 * defaultFactor),
                "bust" to round1(3.8 * defaultFactor),
                "waist" to round1(4.2 * defaultFactor),
                "hip" to round1(3.9 * defaultFactor),
                "shoulderBreadth" to round1(2.2 * defaultFactor),
                "shoulder" to round1(2.4 * defaultFactor),
                "armLength" to round1(2.8 * defaultFactor),
                "legLength" to round1(3.2 * defaultFactor),
                "shoulderToCrotch" to round1(3.0 * defaultFactor)
            )
            val finalConfMap = finalMeasurements.keys.associateWith { round2(finalConfidence) }.toMutableMap()
            var usedModelVersion = "ondevice-pose-depth-v1"

            // Try BodyM-trained FastAPI ML backend if configured & reachable
            val frontB64 = ImageEncodingHelper.uriToCompressedBase64(context, frontUri, maxDim = 640, quality = 80).orEmpty()
            val sideB64 = if (sideUri != null) ImageEncodingHelper.uriToCompressedBase64(context, sideUri, maxDim = 640, quality = 80).orEmpty() else ""
            if (frontB64.isNotBlank()) {
                val apiRes = runCatching {
                    com.tailortwins.viste.data.repository.BackendRepository(context).predictBodyMeasurements(
                        heightCm = userHeightCm,
                        frontImageBase64 = frontB64,
                        sideImageBase64 = sideB64
                    )
                }.getOrNull()
                val body = apiRes?.getOrNull()
                if (body != null && body.status == "success" && body.measurementsCm.isNotEmpty()) {
                    finalMeasurements.putAll(body.measurementsCm)
                    if (body.confidenceValues.isNotEmpty()) finalConfMap.putAll(body.confidenceValues)
                    if (body.errorRangesCm.isNotEmpty()) finalErrors.putAll(body.errorRangesCm)
                    if (body.overallConfidence > 0.0) finalConfidence = body.overallConfidence
                    if (body.modelVersion.isNotBlank()) usedModelVersion = body.modelVersion
                    qualityWarnings.addAll(body.warnings)
                } else {
                    qualityWarnings.add("ML backend offline; using on-device pose-depth fallback (verify with tailor tape).")
                }
            }

            val modeLabel = when {
                usedModelVersion.startsWith("bodym") && sideCalibrated -> "BodyM AI Front + Side ($usedModelVersion)"
                usedModelVersion.startsWith("bodym") -> "BodyM AI Front Only ($usedModelVersion)"
                computed.third && sideCalibrated -> "On-Device Front + Side (AI Estimate)"
                sideCalibrated -> "On-Device Upper Front + Side (AI Estimate)"
                computed.third -> "On-Device Front Full-Body Only (AI Estimate)"
                else -> "On-Device Upper-Body Only (AI Estimate)"
            }
            val annotated = drawPoseOverlay(bitmap, pose)
            val pct = (finalConfidence * 100).toInt()
            val summary = "$modeLabel • Confidence $pct% (Verify cm values before stitching)"

            Result.success(
                PoseEstimationResult(
                    measurementsCm = finalMeasurements,
                    confidence = round2(finalConfidence),
                    fullBodyDetected = computed.third,
                    sideViewCalibrated = sideCalibrated,
                    captureMode = modeLabel,
                    warnings = qualityWarnings.distinct(),
                    summaryMessage = summary,
                    annotatedBitmap = annotated,
                    confidenceValues = finalConfMap,
                    errorRangesCm = finalErrors,
                    modelVersion = usedModelVersion
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Pure geometric anthropometric conversion from 2D front + optional side depth ratio
     * using Ramanujan ellipse perimeter to tailoring dimensions in cm.
     */
    fun estimateFromLandmarkPoints(
        userHeightCm: Double,
        nose: LandmarkPoint?,
        leftShoulder: LandmarkPoint,
        rightShoulder: LandmarkPoint,
        leftElbow: LandmarkPoint?,
        rightElbow: LandmarkPoint?,
        leftWrist: LandmarkPoint?,
        rightWrist: LandmarkPoint?,
        leftHip: LandmarkPoint?,
        rightHip: LandmarkPoint?,
        leftKnee: LandmarkPoint?,
        rightKnee: LandmarkPoint?,
        leftAnkle: LandmarkPoint?,
        rightAnkle: LandmarkPoint?,
        leftHeel: LandmarkPoint?,
        rightHeel: LandmarkPoint?,
        sideDepthChestRatio: Double? = null,
        sideDepthWaistRatio: Double? = null,
        sideDepthHipRatio: Double? = null
    ): Triple<Map<String, Double>, Double, Boolean> {
        val safeHeight = userHeightCm.coerceIn(110.0, 220.0)
        val midShoulderX = (leftShoulder.x + rightShoulder.x) / 2f
        val midShoulderY = (leftShoulder.y + rightShoulder.y) / 2f

        val hasHips = leftHip != null && rightHip != null
        val midHipY = if (hasHips) (leftHip!!.y + rightHip!!.y) / 2f else null

        val bottomAnkleY = listOfNotNull(leftHeel?.y, rightHeel?.y, leftAnkle?.y, rightAnkle?.y).maxOrNull()
        val topHeadY: Float = if (nose != null) {
            val shoulderToNose = abs(midShoulderY - nose.y)
            nose.y - shoulderToNose * 0.65f
        } else {
            midShoulderY - (safeHeight.toFloat() * 0.16f)
        }

        val fullBodyDetected = bottomAnkleY != null && nose != null && (bottomAnkleY - topHeadY) > 120f

        val cmPerPixel: Double = when {
            fullBodyDetected -> {
                // Top-of-skull to ankle/heel covers ~97% of full standing height
                val pixelHeight = (bottomAnkleY!! - topHeadY).toDouble().coerceAtLeast(100.0)
                (safeHeight * 0.97) / pixelHeight
            }
            midHipY != null && abs(midHipY - midShoulderY) > 40f -> {
                // Standard human torso (shoulder-to-hip) is ~30% of standing height
                val torsoPx = abs(midHipY - midShoulderY).toDouble()
                (safeHeight * 0.30) / torsoPx
            }
            else -> {
                // Fallback from biacromial shoulder span (~23.5% of height)
                val shoulderPx = hypot(
                    (leftShoulder.x - rightShoulder.x).toDouble(),
                    (leftShoulder.y - rightShoulder.y).toDouble()
                ).coerceAtLeast(40.0)
                (safeHeight * 0.235) / shoulderPx
            }
        }

        // ML Kit tracks glenohumeral shoulder joints; tailoring seam-to-seam shoulder width is ~8% wider
        val rawJointShoulderCm = hypot(
            (leftShoulder.x - rightShoulder.x).toDouble(),
            (leftShoulder.y - rightShoulder.y).toDouble()
        ) * cmPerPixel
        val shoulderWidthCm = (rawJointShoulderCm * 1.08).coerceIn(32.0, 56.0)
        val backWidthCm = (shoulderWidthCm * 0.92).coerceIn(28.0, 52.0)

        // Torso & hip widths in cm, using Ramanujan ellipse perimeter when side-view depth is calibrated
        val chestWidthCm = (shoulderWidthCm * 0.86).coerceIn(24.0, 46.0)
        val chestDepthCm = (chestWidthCm * (sideDepthChestRatio ?: 0.72)).coerceIn(16.0, 36.0)
        val bustCm = ellipsePerimeterCm(chestWidthCm, chestDepthCm).coerceIn(74.0, 140.0)
        val underbustCm = (bustCm * 0.89).coerceIn(64.0, 128.0)

        val hipWidthCm = if (hasHips) {
            (hypot(
                (leftHip!!.x - rightHip!!.x).toDouble(),
                (leftHip.y - rightHip.y).toDouble()
            ) * cmPerPixel * 1.24).coerceIn(26.0, 54.0)
        } else {
            chestWidthCm * 1.05
        }
        val hipDepthCm = (hipWidthCm * (sideDepthHipRatio ?: 0.70)).coerceIn(17.0, 38.0)
        val hipCm = max(bustCm * 0.96, ellipsePerimeterCm(hipWidthCm, hipDepthCm)).coerceIn(78.0, 148.0)

        val waistWidthCm = chestWidthCm * 0.82
        val waistDepthCm = (waistWidthCm * (sideDepthWaistRatio ?: 0.68)).coerceIn(14.0, 34.0)
        val waistCm = if (sideDepthWaistRatio != null) {
            ellipsePerimeterCm(waistWidthCm, waistDepthCm).coerceIn(58.0, 130.0)
        } else if (hasHips) {
            ((bustCm * 0.80) * 0.55 + (hipCm * 0.78) * 0.45).coerceIn(58.0, 130.0)
        } else {
            (bustCm * 0.81).coerceIn(58.0, 130.0)
        }

        // Sleeve length: shoulder -> elbow -> wrist (pick highest-confidence visible arm)
        val leftArmCm = armLengthCm(leftShoulder, leftElbow, leftWrist, cmPerPixel)
        val rightArmCm = armLengthCm(rightShoulder, rightElbow, rightWrist, cmPerPixel)
        val sleeveCm = listOfNotNull(leftArmCm, rightArmCm).average().let {
            if (it.isNaN()) safeHeight * 0.34 else it
        }.coerceIn(18.0, 72.0)

        val torsoCm = if (midHipY != null) {
            (abs(midHipY - midShoulderY) * cmPerPixel).coerceIn(34.0, 62.0)
        } else {
            safeHeight * 0.30
        }

        val blouseLengthCm = (torsoCm * 0.74).coerceIn(32.0, 48.0)
        val shirtLengthCm = (torsoCm * 1.42).coerceIn(62.0, 86.0)
        val topLengthCm = (safeHeight * 0.62).coerceIn(78.0, 122.0)

        val legCm = if (midHipY != null && bottomAnkleY != null && bottomAnkleY > midHipY) {
            ((bottomAnkleY - midHipY) * cmPerPixel).coerceIn(72.0, 118.0)
        } else if (midHipY != null && (leftKnee != null || rightKnee != null)) {
            val kneeY = listOfNotNull(leftKnee?.y, rightKnee?.y).average().toFloat()
            ((kneeY - midHipY) * 1.88 * cmPerPixel).coerceIn(72.0, 118.0)
        } else {
            safeHeight * 0.56
        }

        val bottomLengthCm = legCm.coerceIn(76.0, 118.0)
        val outseamCm = bottomLengthCm
        val inseamCm = (bottomLengthCm * 0.76).coerceIn(58.0, 92.0)
        val riseCm = (outseamCm - inseamCm).coerceIn(20.0, 36.0)
        val thighCm = (hipCm * 0.58).coerceIn(42.0, 78.0)
        val kneeCm = (thighCm * 0.70).coerceIn(32.0, 54.0)
        val bottomWidthCm = (kneeCm * 0.88).coerceIn(28.0, 50.0)
        val armholeCm = (bustCm * 0.43).coerceIn(33.0, 56.0)
        val neckCm = (bustCm * 0.38).coerceIn(30.0, 48.0)
        val upperArmCm = (bustCm * 0.33).coerceIn(24.0, 44.0)
        val cuffCm = (upperArmCm * 0.74).coerceIn(18.0, 28.0)
        val frontNeckDepthCm = 15.0
        val backNeckDepthCm = 19.0

        val likelihoods = listOfNotNull(
            leftShoulder.likelihood,
            rightShoulder.likelihood,
            leftHip?.likelihood,
            rightHip?.likelihood,
            leftAnkle?.likelihood,
            rightAnkle?.likelihood
        )
        val avgLikelihood = if (likelihoods.isEmpty()) 0.7 else likelihoods.average()
        val confidence = if (fullBodyDetected) {
            avgLikelihood.coerceIn(0.65, 0.94)
        } else {
            (avgLikelihood * 0.85).coerceIn(0.50, 0.82)
        }

        val result = linkedMapOf(
            "height" to round1(safeHeight),
            "bust" to round1(bustCm),
            "chest" to round1(bustCm),
            "underbust" to round1(underbustCm),
            "waist" to round1(waistCm),
            "hip" to round1(hipCm),
            "shoulder" to round1(shoulderWidthCm),
            "shoulderBreadth" to round1(shoulderWidthCm * 0.94),
            "backWidth" to round1(backWidthCm),
            "sleeveLength" to round1(sleeveCm),
            "armLength" to round1(sleeveCm),
            "armhole" to round1(armholeCm),
            "bicep" to round1(upperArmCm),
            "elbow" to round1(upperArmCm * 0.88),
            "forearm" to round1(upperArmCm * 0.82),
            "wrist" to round1(cuffCm * 0.72),
            "blouseLength" to round1(blouseLengthCm),
            "shirtLength" to round1(shirtLengthCm),
            "frontLength" to round1(topLengthCm),
            "backLength" to round1(topLengthCm * 1.02),
            "topLength" to round1(topLengthCm),
            "bottomLength" to round1(bottomLengthCm),
            "legLength" to round1(inseamCm),
            "shoulderToCrotch" to round1(safeHeight * 0.37),
            "outseam" to round1(outseamCm),
            "inseam" to round1(inseamCm),
            "rise" to round1(riseCm),
            "thigh" to round1(thighCm),
            "knee" to round1(kneeCm),
            "calf" to round1(thighCm * 0.66),
            "ankle" to round1(bottomWidthCm * 0.62),
            "bottomWidth" to round1(bottomWidthCm),
            "neck" to round1(neckCm),
            "frontNeckDepth" to frontNeckDepthCm,
            "backNeckDepth" to backNeckDepthCm,
            "upperArm" to round1(upperArmCm),
            "cuff" to round1(cuffCm)
        )

        return Triple(result, round2(confidence), fullBodyDetected)
    }

    private fun ellipsePerimeterCm(widthCm: Double, depthCm: Double): Double {
        val a = widthCm / 2.0
        val b = depthCm / 2.0
        return PI * (3.0 * (a + b) - sqrt(((3.0 * a + b) * (a + 3.0 * b)).coerceAtLeast(1.0)))
    }

    private fun validateImageQuality(bitmap: Bitmap, label: String): List<String> {
        val warnings = mutableListOf<String>()
        if (bitmap.width < 420 || bitmap.height < 420) {
            warnings.add("$label resolution is low (${bitmap.width}x${bitmap.height}); move closer or use higher-res photo.")
        }
        var sumLuma = 0L
        var count = 0
        val stepX = (bitmap.width / 24).coerceAtLeast(1)
        val stepY = (bitmap.height / 24).coerceAtLeast(1)
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                sumLuma += (0.299 * r + 0.587 * g + 0.114 * b).toLong()
                count++
                x += stepX
            }
            y += stepY
        }
        if (count > 0) {
            val avg = sumLuma.toDouble() / count
            if (avg < 40.0) warnings.add("$label appears very dark; improve lighting.")
            if (avg > 238.0) warnings.add("$label appears overexposed; avoid harsh backlight.")
        }
        // Lightweight sharpness gradient check (detects motion blur / out-of-focus photos)
        var edgeDiffSum = 0L
        var edgeCount = 0
        val sy = (bitmap.height / 32).coerceAtLeast(1)
        val sx = (bitmap.width / 32).coerceAtLeast(1)
        var yy = sy
        while (yy < bitmap.height - sy) {
            var xx = sx
            while (xx < bitmap.width - sx) {
                val c0 = bitmap.getPixel(xx, yy) and 0xFF
                val c1 = bitmap.getPixel(xx + 1, yy) and 0xFF
                val c2 = bitmap.getPixel(xx, yy + 1) and 0xFF
                edgeDiffSum += abs(c0 - c1) + abs(c0 - c2)
                edgeCount++
                xx += sx
            }
            yy += sy
        }
        if (edgeCount > 0 && (edgeDiffSum.toDouble() / edgeCount) < 4.5) {
            warnings.add("$label appears blurry or low contrast; hold phone steady in brighter lighting.")
        }
        return warnings
    }

    private fun estimateSideDepthRatios(sideBitmap: Bitmap, sidePose: Pose): Triple<Double, Double, Double>? {
        val ls = sidePose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER)
        val rs = sidePose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER)
        val lh = sidePose.getPoseLandmark(PoseLandmark.LEFT_HIP)
        val rh = sidePose.getPoseLandmark(PoseLandmark.RIGHT_HIP)
        val nose = sidePose.getPoseLandmark(PoseLandmark.NOSE)
        val ankle = sidePose.getPoseLandmark(PoseLandmark.LEFT_ANKLE)
            ?: sidePose.getPoseLandmark(PoseLandmark.RIGHT_ANKLE)

        val shoulderY = listOfNotNull(ls?.position?.y, rs?.position?.y).average().takeIf { !it.isNaN() } ?: return null
        val hipY = listOfNotNull(lh?.position?.y, rh?.position?.y).average().takeIf { !it.isNaN() } ?: return null
        val spanPx = if (nose != null && ankle != null) {
            abs(ankle.position.y - nose.position.y).toDouble().coerceAtLeast(120.0)
        } else {
            (abs(hipY - shoulderY) / 0.30).coerceAtLeast(100.0)
        }

        // Measure body foreground horizontal depth vs person height in side view
        fun horizontalSpanRatioAt(yPos: Double): Double? {
            val y = yPos.toInt().coerceIn(2, sideBitmap.height - 3)
            val centerX = listOfNotNull(ls?.position?.x, lh?.position?.x).average().toInt()
                .coerceIn(10, sideBitmap.width - 10)
            // Sample background edge color at x=4 vs person center to find clothing/body extent
            val bgPixel = sideBitmap.getPixel(4, y)
            val bgLuma = lumaOf(bgPixel)
            var leftEdge = centerX
            var rightEdge = centerX
            val maxSearch = (spanPx * 0.25).toInt().coerceAtLeast(40)
            for (dx in 1..maxSearch) {
                val lx = centerX - dx
                if (lx >= 0 && abs(lumaOf(sideBitmap.getPixel(lx, y)) - bgLuma) > 22) leftEdge = lx
                val rx = centerX + dx
                if (rx < sideBitmap.width && abs(lumaOf(sideBitmap.getPixel(rx, y)) - bgLuma) > 22) rightEdge = rx
            }
            val depthPx = (rightEdge - leftEdge).toDouble()
            return if (depthPx > 12.0) (depthPx / (spanPx * 0.20)).coerceIn(0.55, 0.92) else null
        }

        val chestY = shoulderY + (hipY - shoulderY) * 0.28
        val waistY = shoulderY + (hipY - shoulderY) * 0.68
        val chestR = horizontalSpanRatioAt(chestY) ?: 0.72
        val waistR = horizontalSpanRatioAt(waistY) ?: 0.68
        val hipR = horizontalSpanRatioAt(hipY) ?: 0.72
        return Triple(chestR, waistR, hipR)
    }

    private fun lumaOf(pixel: Int): Double {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    private fun armLengthCm(
        shoulder: LandmarkPoint,
        elbow: LandmarkPoint?,
        wrist: LandmarkPoint?,
        cmPerPixel: Double
    ): Double? {
        if (elbow == null) return null
        val upper = hypot((elbow.x - shoulder.x).toDouble(), (elbow.y - shoulder.y).toDouble())
        val lower = if (wrist != null) {
            hypot((wrist.x - elbow.x).toDouble(), (wrist.y - elbow.y).toDouble())
        } else {
            upper * 0.88
        }
        return (upper + lower) * cmPerPixel
    }

    private fun decodeOrientedBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        while (max(boundsOpts.outWidth, boundsOpts.outHeight) / sampleSize > maxDimension) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val rotationDegrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }

        if (rotationDegrees == 0f) return decoded
        val matrix = Matrix().apply { postRotate(rotationDegrees) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated != decoded) decoded.recycle()
        return rotated
    }

    private fun drawPoseOverlay(source: Bitmap, pose: Pose): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val strokeScale = (max(out.width, out.height) / 720f).coerceAtLeast(1f)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2563EB")
            strokeWidth = 4f * strokeScale
            style = Paint.Style.STROKE
        }
        val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F59E0B")
            strokeWidth = 4.5f * strokeScale
            style = Paint.Style.STROKE
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#10B981")
            style = Paint.Style.FILL
        }

        fun connect(aType: Int, bType: Int, paint: Paint = linePaint) {
            val a = pose.getPoseLandmark(aType) ?: return
            val b = pose.getPoseLandmark(bType) ?: return
            if (a.inFrameLikelihood < 0.3f || b.inFrameLikelihood < 0.3f) return
            canvas.drawLine(a.position.x, a.position.y, b.position.x, b.position.y, paint)
        }

        // Key tailoring measurement lines (Gold)
        connect(PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER, measurePaint)
        connect(PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP, measurePaint)

        // Torso & limbs (Royal Blue)
        connect(PoseLandmark.LEFT_SHOULDER, PoseLandmark.LEFT_HIP)
        connect(PoseLandmark.RIGHT_SHOULDER, PoseLandmark.RIGHT_HIP)
        connect(PoseLandmark.LEFT_SHOULDER, PoseLandmark.LEFT_ELBOW)
        connect(PoseLandmark.LEFT_ELBOW, PoseLandmark.LEFT_WRIST)
        connect(PoseLandmark.RIGHT_SHOULDER, PoseLandmark.RIGHT_ELBOW)
        connect(PoseLandmark.RIGHT_ELBOW, PoseLandmark.RIGHT_WRIST)
        connect(PoseLandmark.LEFT_HIP, PoseLandmark.LEFT_KNEE)
        connect(PoseLandmark.LEFT_KNEE, PoseLandmark.LEFT_ANKLE)
        connect(PoseLandmark.RIGHT_HIP, PoseLandmark.RIGHT_KNEE)
        connect(PoseLandmark.RIGHT_KNEE, PoseLandmark.RIGHT_ANKLE)

        // Landmark points
        val keyTypes = listOf(
            PoseLandmark.NOSE,
            PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER,
            PoseLandmark.LEFT_ELBOW, PoseLandmark.RIGHT_ELBOW,
            PoseLandmark.LEFT_WRIST, PoseLandmark.RIGHT_WRIST,
            PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP,
            PoseLandmark.LEFT_KNEE, PoseLandmark.RIGHT_KNEE,
            PoseLandmark.LEFT_ANKLE, PoseLandmark.RIGHT_ANKLE
        )
        for (type in keyTypes) {
            val lm = pose.getPoseLandmark(type) ?: continue
            if (lm.inFrameLikelihood >= 0.3f) {
                canvas.drawCircle(lm.position.x, lm.position.y, 6f * strokeScale, dotPaint)
            }
        }
        return out
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
