/*
 * Copyright 2026 Onsentia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package org.radarbase.huawei.route

import com.fasterxml.jackson.databind.ObjectMapper
import org.apache.avro.specific.SpecificRecord
import org.radarbase.huawei.converter.FieldValues
import org.radarcns.connector.huawei.HuaweiActiveHours
import org.radarcns.connector.huawei.HuaweiCgmBloodGlucose
import org.radarcns.connector.huawei.HuaweiContinuousActivityStatistics
import org.radarcns.connector.huawei.HuaweiContinuousAltitudeStatistics
import org.radarcns.connector.huawei.HuaweiContinuousBloodGlucoseStatistics
import org.radarcns.connector.huawei.HuaweiContinuousBodyBloodPressureStatistics
import org.radarcns.connector.huawei.HuaweiContinuousBreatheRateStatistics
import org.radarcns.connector.huawei.HuaweiContinuousCaloriesBurnt
import org.radarcns.connector.huawei.HuaweiContinuousCaloriesBurntTotal
import org.radarcns.connector.huawei.HuaweiContinuousDistanceDelta
import org.radarcns.connector.huawei.HuaweiContinuousDistanceTotal
import org.radarcns.connector.huawei.HuaweiContinuousEcgDetail
import org.radarcns.connector.huawei.HuaweiContinuousExerciseIntensity
import org.radarcns.connector.huawei.HuaweiContinuousExerciseIntensityV2
import org.radarcns.connector.huawei.HuaweiContinuousExerciseIntensityV2Statistics
import org.radarcns.connector.huawei.HuaweiContinuousSleepFragment
import org.radarcns.connector.huawei.HuaweiContinuousSpo2Statistics
import org.radarcns.connector.huawei.HuaweiContinuousStepsDelta
import org.radarcns.connector.huawei.HuaweiContinuousStepsTotal
import org.radarcns.connector.huawei.HuaweiDailyActivitySummary
import org.radarcns.connector.huawei.HuaweiEmotion
import org.radarcns.connector.huawei.HuaweiHealthRecordDynamicBp
import org.radarcns.connector.huawei.HuaweiHealthRecordHeartRateAlert
import org.radarcns.connector.huawei.HuaweiHealthRecordHyperthermia
import org.radarcns.connector.huawei.HuaweiHealthRecordLowSpo2Alert
import org.radarcns.connector.huawei.HuaweiHealthRecordMenstrualCycle
import org.radarcns.connector.huawei.HuaweiHealthRecordSleep
import org.radarcns.connector.huawei.HuaweiHeartRateVariability
import org.radarcns.connector.huawei.HuaweiRestingCaloriesStatistics
import org.radarcns.connector.huawei.HuaweiSleepOnOffBedRecord
import org.radarcns.connector.huawei.HuaweiSleepRespiratoryDetail
import org.radarcns.connector.huawei.HuaweiSleepRespiratoryEvent
import org.radarcns.connector.huawei.HuaweiStatistics
import org.radarcns.connector.huawei.HuaweiTemperature
import org.radarcns.connector.huawei.HuaweiVo2Max
import java.time.Instant

/**
 * Registry of every Huawei Health Kit data type this connector supports, mapping each one to the
 * Kafka Connect REST endpoint (`sampleSet:polymerize`, `healthRecords`, or `activityRecords`) and
 * Avro record type documented in the `radar-huawei-connector` schema specification
 * (RADAR-base/RADAR-Schemas, `huawei_schemas` branch).
 *
 * Huawei `dataTypeName`/`subDataTypeName` values below are taken verbatim from that
 * specification's `doc` strings (prefixed with the vendor namespace `com.huawei.`), which in turn
 * describe the Huawei Health Kit REST Data API's own data type identifiers.
 *
 * Field-value key names used in the record builders are the `fieldName`s documented in Huawei's
 * per-data-type references. Their casing is not consistent across data types (e.g.
 * `steps_delta` and `sleep_state` but `emotionStatus` and `onOffBedState`), so each key is taken
 * from its own data type's reference; keys not documented there are marked best-effort.
 *
 * @author yatharthranjan
 */
object HuaweiRouteFactory {

    private const val VENDOR_PREFIX = "com.huawei."
    private val MAPPER = ObjectMapper()

    private fun Instant.toEpoch(): Double = toEpochMilli() / 1000.0

    private fun HuaweiStatistics.Builder.populateCommon(
        startTime: Instant,
        endTime: Instant?,
        timeReceived: Instant,
        fields: FieldValues,
    ) {
        time = startTime.toEpoch()
        this.timeReceived = timeReceived.toEpoch()
        this.endTime = endTime?.toEpoch()
        avg = fields.getDouble("avg")
        max = fields.getDouble("max")
        min = fields.getDouble("min")
        last = fields.getDouble("last")
        // Stress statistics documents its count as "measure_count".
        count = fields.getInt("count", "measure_count")
    }

    /** A data type's config key, Huawei data type name and default topic. */
    private data class TypeName(val key: String, val dataType: String, val topic: String)

    /** Data types that reuse the generic [HuaweiStatistics] schema. */
    private val genericStatisticsTypes = listOf(
        TypeName(
            "continuous_body_temperature_rest_statistics",
            "continuous.body.temperature.rest.statistics",
            "connect_huawei_continuous_body_temperature_rest_statistics",
        ),
        TypeName(
            "continuous_calories_bmr_statistics",
            "continuous.calories.bmr.statistics",
            "connect_huawei_continuous_calories_bmr_statistics",
        ),
        TypeName(
            "continuous_exercise_heart_rate_statistics",
            "continuous.exercise_heart_rate.statistics",
            "connect_huawei_continuous_exercise_heart_rate_statistics",
        ),
        TypeName(
            "continuous_power_statistics",
            "continuous.power.statistics",
            "connect_huawei_continuous_power_statistics",
        ),
        TypeName(
            "continuous_speed_statistics",
            "continuous.speed.statistics",
            "connect_huawei_continuous_speed_statistics",
        ),
        TypeName(
            "continuous_steps_rate_statistics",
            "continuous.steps.rate.statistics",
            "connect_huawei_continuous_steps_rate_statistics",
        ),
        TypeName(
            "continuous_stroke_rate_statistics",
            "continuous.stroke_rate.statistics",
            "connect_huawei_continuous_stroke_rate_statistics",
        ),
        TypeName(
            "instantaneous_resting_heart_rate_statistics",
            "instantaneous.resting_heart_rate.statistics",
            "connect_huawei_instantaneous_resting_heart_rate_statistics",
        ),
        TypeName(
            "instantaneous_stress_statistics",
            "instantaneous.stress.statistics",
            "connect_huawei_instantaneous_stress_statistics",
        ),
        TypeName("vo2max_statistics", "vo2max.statistics", "connect_huawei_vo2max_statistics"),
    )

    /**
     * Keys of [genericStatisticsTypes] whose data type Huawei rejected live with
     * "Invalid dataTypeName" (none appears in Huawei's data type references either), so disabled
     * unless explicitly enabled.
     */
    private val undocumentedStatisticsTypes = setOf(
        "continuous_body_temperature_rest_statistics",
        "continuous_calories_bmr_statistics",
        "continuous_exercise_heart_rate_statistics",
        "continuous_power_statistics",
        "continuous_speed_statistics",
        "continuous_steps_rate_statistics",
        "continuous_stroke_rate_statistics",
    )

    /** Full registry of Huawei Health Kit data types supported by this connector. */
    val definitions: List<HuaweiRouteDefinition> = buildList {
        add(
            HuaweiRouteDefinition(
                "activity_record",
                "connect_huawei_activity_record",
            ) { repo, topic, apiUrl ->
                HuaweiActivityRecordRoute(repo, topic, apiUrl)
            },
        )

        // cgm_blood_glucose (+ .statistics variant)
        add(
            sampleSetDefinition(
                "cgm_blood_glucose",
                "cgm_blood_glucose",
                "connect_huawei_cgm_blood_glucose",
            ) { f, start, _, received ->
                HuaweiCgmBloodGlucose.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    level = f.getDouble("level")
                }.build()
            },
        )
        add(
            sampleSetDefinition(
                "cgm_blood_glucose_statistics",
                "cgm_blood_glucose.statistics",
                "connect_huawei_cgm_blood_glucose_statistics",
            ) { f, start, _, received ->
                HuaweiCgmBloodGlucose.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    avg = f.getInt("avg")
                    max = f.getInt("max")
                    min = f.getInt("min")
                    last = f.getInt("last")
                }.build()
            },
        )

        add(
            // "com.huawei.daily_activity_summary" is itself a documented "Atomic Sampling
            // Statistical Data Type" (per the official "Daily Activity Data" reference) queried by
            // day via dailyPolymerize - it is not derived from a separate raw type, and it is NOT
            // the separate sampleConfigs-based "Workout Goals" endpoint. Its field names are
            // camelCase (matching the Avro schema field names directly), unlike most other Huawei
            // data types' snake_case field names.
            sampleSetDefinition(
                "daily_activity_summary",
                "daily_activity_summary",
                "connect_huawei_daily_activity_summary",
                useDailyPolymerize = true,
            ) { f, start, end, received ->
                HuaweiDailyActivitySummary.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    steps = f.getInt("steps")
                    activeCalories = f.getInt("activeCalories")
                    exerciseTime = f.getInt("exerciseTime")
                    activeHours = f.getInt("activeHours")
                    stepsGoal = f.getInt("stepsGoal")
                    activeCaloriesGoal = f.getInt("activeCaloriesGoal")
                    exerciseTimeGoal = f.getInt("exerciseTimeGoal")
                    activeHoursGoal = f.getInt("activeHoursGoal")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "active_hours",
                "active_hours",
                "connect_huawei_active_hours",
            ) { f, start, end, received ->
                f.toRawActiveHours(start, end, received)
            },
        )
        add(
            sampleSetDefinition(
                "active_hours_statistics",
                "active_hours.statistics",
                "connect_huawei_active_hours_statistics",
            ) { f, start, end, received ->
                f.toActiveHoursStatistics(start, end, received)
            },
        )

        add(
            sampleSetDefinition(
                "continuous_activity_fragment",
                "continuous.activity.fragment",
                "connect_huawei_continuous_activity_fragment",
            ) { f, start, end, received ->
                f.toContinuousActivityStatistics(start, end, received)
            },
        )
        add(
            sampleSetDefinition(
                "continuous_activity_statistics",
                "continuous.activity.statistics",
                "connect_huawei_continuous_activity_statistics",
                // Rejected live with "Invalid dataTypeName" for com.huawei.continuous.activity.
                enabledByDefault = false,
            ) { f, start, end, received ->
                f.toContinuousActivityStatistics(start, end, received)
            },
        )

        add(
            sampleSetDefinition(
                "continuous_altitude_statistics",
                "continuous.altitude.statistics",
                "connect_huawei_continuous_altitude_statistics",
                // Statistics variant is documented under "continuous.", but its underlying raw
                // detailed data type is "com.huawei.instantaneous.altitude" - a different
                // namespace, per the official "Altitude" data type reference.
                queryDataTypeSuffix = "instantaneous.altitude",
                useDailyPolymerize = true,
            ) { f, start, end, received ->
                HuaweiContinuousAltitudeStatistics.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    avg = f.getDouble("avg")
                    max = f.getDouble("max")
                    min = f.getDouble("min")
                    ascentTotal = f.getDouble("ascent_total")
                    descentTotal = f.getDouble("descent_total")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "continuous_blood_glucose_statistics",
                "continuous.blood_glucose.statistics",
                "connect_huawei_continuous_blood_glucose_statistics",
                // Raw detailed type is "com.huawei.instantaneous.blood_glucose" per the official
                // "Blood Glucose" reference.
                queryDataTypeSuffix = "instantaneous.blood_glucose",
            ) { f, start, end, received ->
                HuaweiContinuousBloodGlucoseStatistics.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    avg = f.getDouble("avg")
                    max = f.getDouble("max")
                    min = f.getDouble("min")
                    correlationWithMealtime = f.getInt("correlate_mealtime")
                    meal = f.getInt("meal")
                    correlationWithSleepState = f.getInt("correlate_sleep")
                    sampleSource = f.getInt("sample_source")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "continuous_breathe_rate_statistics",
                "continuous.breathe_rate.statistics",
                "connect_huawei_continuous_breathe_rate_statistics",
                // Statistics variant is documented under "continuous.", but its underlying raw
                // detailed data type is "com.huawei.instantaneous.breathe_rate" - the same
                // namespace mismatch already confirmed for SpO2/Altitude.
                queryDataTypeSuffix = "instantaneous.breathe_rate",
                useDailyPolymerize = true,
            ) { f, start, end, received ->
                HuaweiContinuousBreatheRateStatistics.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    // camelCase per the official "Respiratory Rate" data type reference.
                    maxBreatheRate = f.getInt("maxBreatheRate")
                    minBreatheRate = f.getInt("minBreatheRate")
                    avgBreatheRate = f.getInt("avgBreatheRate")
                    minBreathrateBaseline = f.getInt("minBreathrateBaseline")
                    maxBreathrateBaseline = f.getInt("maxBreathrateBaseline")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "continuous_body_blood_pressure_statistics",
                "continuous.body.blood_pressure.statistics",
                "connect_huawei_continuous_body_blood_pressure_statistics",
                // Raw detailed type is "com.huawei.instantaneous.blood_pressure" per the official
                // "Blood Pressure" reference.
                queryDataTypeSuffix = "instantaneous.blood_pressure",
            ) { f, start, end, received ->
                HuaweiContinuousBodyBloodPressureStatistics.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    systolicPressureAvg = f.getDouble("systolic_pressure_avg")
                    systolicPressureMax = f.getDouble("systolic_pressure_max")
                    systolicPressureMin = f.getDouble("systolic_pressure_min")
                    diastolicPressureAvg = f.getDouble("diastolic_pressure_avg")
                    diastolicPressureMax = f.getDouble("diastolic_pressure_max")
                    diastolicPressureMin = f.getDouble("diastolic_pressure_min")
                    sphygmusAvg = f.getDouble("sphygmus_avg")
                    sphygmusMax = f.getDouble("sphygmus_max")
                    sphygmusMin = f.getDouble("sphygmus_min")
                    sphygmusLast = f.getDouble("sphygmus_last")
                }.build()
            },
        )

        genericStatisticsTypes.forEach { (key, dataType, topic) ->
            add(
                sampleSetDefinition(
                    key,
                    dataType,
                    topic,
                    enabledByDefault = key !in undocumentedStatisticsTypes,
                ) { f, start, end, received ->
                    HuaweiStatistics.newBuilder().apply {
                        populateCommon(
                            start,
                            end,
                            received,
                            f,
                        )
                    }.build()
                },
            )
        }

        // Statistics variants whose "continuous."-labelled name doesn't match their underlying
        // raw detailed data type's namespace (it's "instantaneous." instead, per the official
        // Health Sampling references) - so they need an explicit queryDataTypeSuffix override
        // rather than the generic loop above.
        listOf(
            TypeName(
                "continuous_heart_rate_statistics",
                "continuous.heart_rate.statistics",
                "connect_huawei_continuous_heart_rate_statistics",
            ) to "instantaneous.heart_rate",
            TypeName(
                "continuous_body_temperature_statistics",
                "continuous.body.temperature.statistics",
                "connect_huawei_continuous_body_temperature_statistics",
            ) to "instantaneous.body.temperature",
            TypeName(
                "continuous_skin_temperature_statistics",
                "continuous.skin.temperature.statistics",
                "connect_huawei_continuous_skin_temperature_statistics",
            ) to "instantaneous.skin.temperature",
        ).forEach { (definition, rawDataType) ->
            val (key, dataType, topic) = definition
            add(
                sampleSetDefinition(
                    key,
                    dataType,
                    topic,
                    queryDataTypeSuffix = rawDataType,
                    useDailyPolymerize = true,
                ) { f, start, end, received ->
                    HuaweiStatistics.newBuilder().apply {
                        populateCommon(
                            start,
                            end,
                            received,
                            f,
                        )
                    }.build()
                },
            )
        }

        add(
            sampleSetDefinition(
                "continuous_body_fat_rate_statistics",
                "continuous.body.fat.rate.statistics",
                "connect_huawei_continuous_body_fat_rate_statistics",
                // Huawei has no separate body fat data type: per the official "Weight" reference,
                // body fat percentage is part of com.huawei.instantaneous.body_weight, whose daily
                // statistics carry it as avg/max/min_body_fat_rate (avg/max/min/last there are the
                // weight itself). Days with a weight but no body fat measurement are skipped.
                queryDataTypeSuffix = "instantaneous.body_weight",
                useDailyPolymerize = true,
            ) { f, start, end, received ->
                val avgBodyFat = f.getDouble("avg_body_fat_rate")
                val maxBodyFat = f.getDouble("max_body_fat_rate")
                val minBodyFat = f.getDouble("min_body_fat_rate")
                if (avgBodyFat == null && maxBodyFat == null && minBodyFat == null) {
                    null
                } else {
                    HuaweiStatistics.newBuilder().apply {
                        time = start.toEpoch()
                        timeReceived = received.toEpoch()
                        endTime = end?.toEpoch()
                        avg = avgBodyFat
                        max = maxBodyFat
                        min = minBodyFat
                    }.build()
                }
            },
        )

        // Individual temperature readings (both share the HuaweiTemperature schema), per the
        // official "Body Temperature" reference: a single float "temperature" field (°C).
        listOf(
            "instantaneous_body_temperature" to "instantaneous.body.temperature",
            "instantaneous_skin_temperature" to "instantaneous.skin.temperature",
        ).forEach { (key, dataType) ->
            add(
                sampleSetDefinition(key, dataType, "connect_huawei_$key") { f, start, _, received ->
                    HuaweiTemperature.newBuilder().apply {
                        time = start.toEpoch()
                        timeReceived = received.toEpoch()
                        temperature = f.getFloat("temperature")
                    }.build()
                },
            )
        }

        add(
            sampleSetDefinition(
                "continuous_calories_burnt",
                "continuous.calories.burnt",
                "connect_huawei_continuous_calories_burnt",
            ) { f, start, end, received ->
                HuaweiContinuousCaloriesBurnt.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    calories = f.getDouble("calories")
                }.build()
            },
        )
        add(
            sampleSetDefinition(
                "continuous_calories_consumed",
                "continuous.calories.consumed",
                "connect_huawei_continuous_calories_consumed",
                // Rejected live with "no default dataCollector found for:
                // com.huawei.continuous.calories.consumed" and absent from Huawei's data type
                // references, so disabled unless explicitly enabled.
                enabledByDefault = false,
            ) { f, start, end, received ->
                HuaweiContinuousCaloriesBurnt.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    calories = f.getDouble("calories")
                }.build()
            },
        )
        add(
            sampleSetDefinition(
                "continuous_calories_burnt_total",
                "continuous.calories.burnt.total",
                "connect_huawei_continuous_calories_burnt_total",
                queryDataTypeSuffix = "continuous.calories.burnt",
                useDailyPolymerize = true,
            ) { f, start, end, received ->
                HuaweiContinuousCaloriesBurntTotal.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    caloriesTotal = f.getDouble("calories_total")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "continuous_distance_delta",
                "continuous.distance.delta",
                "connect_huawei_continuous_distance_delta",
            ) { f, start, end, received ->
                HuaweiContinuousDistanceDelta.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    distanceDelta = f.getDouble("distance_delta")
                }.build()
            },
        )
        add(
            sampleSetDefinition(
                "continuous_distance_total",
                "continuous.distance.total",
                "connect_huawei_continuous_distance_total",
                queryDataTypeSuffix = "continuous.distance.delta",
                useDailyPolymerize = true,
            ) { f, start, end, received ->
                HuaweiContinuousDistanceTotal.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    distance = f.getDouble("distance")
                }.build()
            },
        )

        add(
            // Keeps its historical key/topic (matching the HuaweiContinuousEcgDetail schema), but
            // is backed by the "ECG Measurement Records" health record type
            // com.huawei.continuous.ecg_record: ECG measurement details
            // (com.huawei.continuous.ecg_detail) are only open through health record queries, as
            // the detail data associated with each record.
            healthRecordDefinition(
                "continuous_ecg_detail",
                "continuous.ecg_record",
                "connect_huawei_continuous_ecg_detail",
                subDataTypes = listOf(VENDOR_PREFIX + "continuous.ecg_detail"),
            ) { f, start, end, received ->
                HuaweiContinuousEcgDetail.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    ecgRecordId = f.recordId
                    ecgType = f.getInt("ecg_type")
                    averageHeartRate = f.getFloat("avg_heart_rate")
                    // Bit flags (1: sinus rhythm, 2: atrial premature beats, ..., 128: poor
                    // signals), documented as a long but only using the low 8 bits.
                    ecgArrhythmiaType = f.getLong("ecg_arrhythmia_type")?.toInt()
                    // Bit flags of user-selected symptoms (bit 0: no discomfort ... bit 9: other).
                    userSymptom = f.getLong("user_symptom")
                    samplingFrequency = f.getInt("sampling_frequency")
                    ecgAlgorithmVersion = f.getString("ecg_algorithm_version")
                    // Name of the device vendor that provided the ECG data.
                    ecgDataSources = f.getString("ecg_data_sources")
                    ecgDataLength = f.getInt("ecg_data_length")
                    packageName = f.getString("package_name")
                    voltageData = f.subData.voltageData()
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "continuous_exercise_intensity",
                "continuous.exercise_intensity",
                "connect_huawei_continuous_exercise_intensity",
            ) { f, start, end, received ->
                f.toContinuousExerciseIntensity(start, end, received)
            },
        )
        add(
            sampleSetDefinition(
                "continuous_exercise_intensity_statistics",
                "continuous.exercise_intensity.statistics",
                "connect_huawei_continuous_exercise_intensity_statistics",
            ) { f, start, end, received ->
                f.toContinuousExerciseIntensity(start, end, received)
            },
        )

        add(
            sampleSetDefinition(
                "continuous_exercise_intensity_v2",
                "continuous.exercise_intensity.v2",
                "connect_huawei_continuous_exercise_intensity_v2",
            ) { f, start, end, received ->
                HuaweiContinuousExerciseIntensityV2.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    exerciseType = f.getInt("exercise_type")
                }.build()
            },
        )
        add(
            sampleSetDefinition(
                "continuous_exercise_intensity_v2_statistics",
                "continuous.exercise_intensity.v2.statistics",
                "connect_huawei_continuous_exercise_intensity_v2_statistics",
            ) { f, start, end, received ->
                HuaweiContinuousExerciseIntensityV2Statistics.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    // Huawei reports this as a single Map<exercise_type, minutes> field
                    // ("intensity_map"), not per-heart-rate-zone durations.
                    intensityMap = f.getIntMap("intensity_map")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "continuous_sleep_fragment",
                "continuous.sleep.fragment",
                "connect_huawei_continuous_sleep_fragment",
            ) { f, start, end, received ->
                HuaweiContinuousSleepFragment.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    sleepState = f.getInt("sleep_state")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "continuous_spo2_statistics",
                "continuous.spo2.statistics",
                "connect_huawei_continuous_spo2_statistics",
                // Statistics variant is documented under "continuous.", but its underlying raw
                // detailed data type is "com.huawei.instantaneous.spo2" - a different namespace,
                // per the official "SpO2" data type reference.
                queryDataTypeSuffix = "instantaneous.spo2",
                useDailyPolymerize = true,
            ) { f, start, end, received ->
                HuaweiContinuousSpo2Statistics.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    saturationAvg = f.getDouble("saturation_avg")
                    saturationMax = f.getDouble("saturation_max")
                    saturationMin = f.getDouble("saturation_min")
                    saturationLast = f.getDouble("saturation_last")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "continuous_steps_delta",
                "continuous.steps.delta",
                "connect_huawei_continuous_steps_delta",
            ) { f, start, end, received ->
                HuaweiContinuousStepsDelta.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    stepsDelta = f.getInt("steps_delta")
                }.build()
            },
        )
        add(
            sampleSetDefinition(
                "continuous_steps_total",
                "continuous.steps.total",
                "connect_huawei_continuous_steps_total",
                queryDataTypeSuffix = "continuous.steps.delta",
                useDailyPolymerize = true,
            ) { f, start, end, received ->
                HuaweiContinuousStepsTotal.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    steps = f.getInt("steps")
                    duration = f.getInt("duration")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "emotion",
                "emotion",
                "connect_huawei_emotion",
            ) { f, start, _, received ->
                HuaweiEmotion.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    emotionStatus = f.getInt("emotionStatus")
                }.build()
            },
        )

        add(
            healthRecordDefinition(
                "health_record_dynamic_bp",
                "health.record.dynamic_bp",
                "connect_huawei_health_record_dynamic_bp",
            ) { f, start, end, received ->
                f.toHealthRecordDynamicBp(start, end, received)
            },
        )
        add(
            healthRecordDefinition(
                "health_record_bradycardia",
                "health.record.bradycardia",
                "connect_huawei_health_record_bradycardia",
            ) { f, start, end, received ->
                f.toHealthRecordHeartRateAlert(start, end, received)
            },
        )
        add(
            healthRecordDefinition(
                "health_record_tachycardia",
                "health.record.tachycardia",
                "connect_huawei_health_record_tachycardia",
            ) { f, start, end, received ->
                f.toHealthRecordHeartRateAlert(start, end, received)
            },
        )
        add(
            healthRecordDefinition(
                "health_record_hyperthermia",
                "health.record.hyperthermia",
                "connect_huawei_health_record_hyperthermia",
            ) { f, start, end, received ->
                HuaweiHealthRecordHyperthermia.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    highBodyTemperatureAlarm = f.getFloat("highBodyTemperatureAlarm")
                }.build()
            },
        )
        add(
            healthRecordDefinition(
                "health_record_low_spo2_alert",
                "health.record.lowSpo2Alert",
                "connect_huawei_health_record_low_spo2_alert",
            ) { f, start, end, received ->
                HuaweiHealthRecordLowSpo2Alert.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    threshold = f.getFloat("threshold")
                    maxSpO2 = f.getFloat("maxSpO2")
                    minSpO2 = f.getFloat("minSpO2")
                }.build()
            },
        )
        add(
            healthRecordDefinition(
                "health_record_menstrual_cycle",
                "health.record.menstrual_cycle",
                "connect_huawei_health_record_menstrual_cycle",
            ) { f, start, end, received ->
                HuaweiHealthRecordMenstrualCycle.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    recordday = f.getInt("recordDay")
                    status = f.getInt("status")
                    substatus = f.getInt("subStatus")
                    remarks = f.getString("remarks")
                    timezone = f.getString("timeZone")
                }.build()
            },
        )
        add(
            healthRecordDefinition(
                "health_record_sleep",
                "health.record.sleep",
                "connect_huawei_health_record_sleep",
            ) { f, start, end, received ->
                HuaweiHealthRecordSleep.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    fallAsleepTime = f.getLong("fall_asleep_time")
                    wakeupTime = f.getLong("wakeup_time")
                    lightSleepTime = f.getInt("light_sleep_time")
                    deepSleepTime = f.getInt("deep_sleep_time")
                    dreamTime = f.getInt("dream_time")
                    awakeTime = f.getInt("awake_time")
                    allSleepTime = f.getInt("all_sleep_time")
                    wakeupCount = f.getInt("wakeup_count")
                    deepSleepPart = f.getInt("deep_sleep_part")
                    sleepScore = f.getInt("sleep_score")
                    sleepLatency = f.getInt("sleep_latency")
                    sleepEfficiency = f.getInt("sleep_efficiency")
                    goBedTime = f.getLong("go_bed_time")
                    sleepType = f.getInt("sleep_type")
                    prepareSleepTime = f.getLong("prepare_sleep_time")
                    offBedTime = f.getLong("off_bed_time")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "heart_rate_variability",
                "heart_rate_variability",
                "connect_huawei_heart_rate_variability",
            ) { f, start, _, received ->
                HuaweiHeartRateVariability.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    // int, milliseconds, (0, 200], per the official "Heart Rate Variability"
                    // reference.
                    heartRateVariabilityRmssd = f.getInt("heartRateVariabilityRMSSD")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "resting_calories_statistics",
                "resting_calories.statistics",
                "connect_huawei_resting_calories_statistics",
            ) { f, start, end, received ->
                HuaweiRestingCaloriesStatistics.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    predictedCalories = f.getFloat("predictedCalories")
                    totalCalories = f.getFloat("totalCalories")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "sleep_on_off_bed_record",
                "sleep.on_off_bed_record",
                "connect_huawei_sleep_on_off_bed_record",
            ) { f, start, _, received ->
                HuaweiSleepOnOffBedRecord.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    onOffBedState = f.getInt("onOffBedState")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "sleep_respiratory_detail",
                "sleep_respiratory_detail",
                "connect_huawei_sleep_respiratory_detail",
            ) { f, start, end, received ->
                HuaweiSleepRespiratoryDetail.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    type = f.getInt("type")
                    value = f.getDouble("value")
                }.build()
            },
        )
        add(
            sampleSetDefinition(
                "sleep_respiratory_event",
                "sleep_respiratory_event",
                "connect_huawei_sleep_respiratory_event",
            ) { f, start, end, received ->
                HuaweiSleepRespiratoryEvent.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    endTime = end?.toEpoch()
                    eventname = f.getInt("eventName")
                }.build()
            },
        )

        add(
            sampleSetDefinition(
                "vo2max",
                "vo2max",
                "connect_huawei_vo2max",
            ) { f, start, _, received ->
                HuaweiVo2Max.newBuilder().apply {
                    time = start.toEpoch()
                    timeReceived = received.toEpoch()
                    vo2max = f.getInt("vo2max")
                }.build()
            },
        )
    }

    /**
     * The raw `com.huawei.active_hours` data type's only documented field is `isActive` (whether
     * that hour had at least moderate-intensity activity) - it has no moderate/high intensity
     * minute breakdown, unlike what [toActiveHoursStatistics] reads.
     */
    private fun FieldValues.toRawActiveHours(
        start: Instant,
        end: Instant?,
        received: Instant,
    ): HuaweiActiveHours = HuaweiActiveHours.newBuilder().apply {
        time = start.toEpoch()
        timeReceived = received.toEpoch()
        endTime = end?.toEpoch()
        activeHours = getInt("isActive")
    }.build()

    /** The `com.huawei.active_hours.statistics` data type's only documented field is `activeHours`
     * (the number of active hours in the statistical period). */
    private fun FieldValues.toActiveHoursStatistics(
        start: Instant,
        end: Instant?,
        received: Instant,
    ): HuaweiActiveHours = HuaweiActiveHours.newBuilder().apply {
        time = start.toEpoch()
        timeReceived = received.toEpoch()
        endTime = end?.toEpoch()
        activeHours = getInt("activeHours")
    }.build()

    private fun FieldValues.toContinuousActivityStatistics(
        start: Instant,
        end: Instant?,
        received: Instant,
    ): HuaweiContinuousActivityStatistics = HuaweiContinuousActivityStatistics.newBuilder().apply {
        time = start.toEpoch()
        timeReceived = received.toEpoch()
        endTime = end?.toEpoch()
        typeOfActivity = getInt("activity_type")
        span = getInt("span")
        fragments = getInt("fragments")
    }.build()

    private fun FieldValues.toContinuousExerciseIntensity(
        start: Instant,
        end: Instant?,
        received: Instant,
    ): HuaweiContinuousExerciseIntensity = HuaweiContinuousExerciseIntensity.newBuilder().apply {
        time = start.toEpoch()
        timeReceived = received.toEpoch()
        endTime = end?.toEpoch()
        intensity = getDouble("intensity")
        span = getInt("span")
    }.build()

    private fun FieldValues.toHealthRecordHeartRateAlert(
        start: Instant,
        end: Instant?,
        received: Instant,
    ): HuaweiHealthRecordHeartRateAlert = HuaweiHealthRecordHeartRateAlert.newBuilder().apply {
        time = start.toEpoch()
        timeReceived = received.toEpoch()
        endTime = end?.toEpoch()
        threshold = getDouble("threshold")
        avgHeartRate = getDouble("avg_heart_rate")
        maxHeartRate = getDouble("max_heart_rate")
        minHeartRate = getDouble("min_heart_rate")
    }.build()

    /**
     * The 24h ambulatory blood pressure monitoring record has ~80 numeric fields, all following
     * the same `<stat><Metric><Period>` naming (e.g. `avgSystolicBpAll`, `maxHeartRateWake`), which
     * Huawei uses verbatim as its camelCase field keys.
     */
    private fun FieldValues.toHealthRecordDynamicBp(
        start: Instant,
        end: Instant?,
        received: Instant,
    ): HuaweiHealthRecordDynamicBp {
        val f = this
        fun i(name: String) = f.getInt(name)
        fun d(name: String) = f.getDouble(name)
        fun l(name: String) = f.getLong(name)
        return HuaweiHealthRecordDynamicBp.newBuilder().apply {
            time = start.toEpoch()
            timeReceived = received.toEpoch()
            endTime = end?.toEpoch()
            planId = f.getString("planID", "planId")
            planStartTime = l("planStartTime")
            planEndTime = l("planEndTime")
            planActualTime = l("planActualTime")
            planStatus = i("planStatus")
            gasBagType = i("gasBagType")
            sleepStartTime = l("sleepStartTime")
            sleepEndTime = l("sleepEndTime")

            validCntAll = i("validCntAll")
            cntAll = i("cntAll")
            maxSystolicBpAll = i("maxSystolicBpAll")
            maxDiastolicBpAll = i("maxDiastolicBpAll")
            maxHeartRateAll = i("maxHeartRateAll")
            midSystolicBpAll = i("midSystolicBpAll")
            midDiastolicBpAll = i("midDiastolicBpAll")
            midHeartRateAll = i("midHeartRateAll")
            minSystolicBpAll = i("minSystolicBpAll")
            minDiastolicBpAll = i("minDiastolicBpAll")
            minHeartRateAll = i("minHeartRateAll")
            avgSystolicBpAll = i("avgSystolicBpAll")
            avgDiastolicBpAll = i("avgDiastolicBpAll")
            avgHeartRateAll = i("avgHeartRateAll")
            stdSystolicBpAll = i("stdSystolicBpAll")
            stdDiastolicBpAll = i("stdDiastolicBpAll")
            stdHeartRateAll = i("stdHeartRateAll")
            coefSystolicBpAll = d("coefSystolicBpAll")
            coefDiastolicBpAll = d("coefDiastolicBpAll")
            coefHeartRateAll = d("coefHeartRateAll")
            loadSystolicBpAll = d("loadSystolicBpAll")
            loadDiastolicBpAll = d("loadDiastolicBpAll")
            dropSystolicBpAll = d("dropSystolicBpAll")
            dropDiastolicBpAll = d("dropDiastolicBpAll")
            peakSystolicBpAll = i("peakSystolicBpAll")
            peakDiastolicBpAll = i("peakDiastolicBpAll")

            validCntWake = i("validCntWake")
            cntWake = i("cntWake")
            maxSystolicBpWake = i("maxSystolicBpWake")
            maxDiastolicBpWake = i("maxDiastolicBpWake")
            maxHeartRateWake = i("maxHeartRateWake")
            midSystolicBpWake = i("midSystolicBpWake")
            midDiastolicBpWake = i("midDiastolicBpWake")
            midHeartRateWake = i("midHeartRateWake")
            minSystolicBpWake = i("minSystolicBpWake")
            minDiastolicBpWake = i("minDiastolicBpWake")
            minHeartRateWake = i("minHeartRateWake")
            avgSystolicBpWake = i("avgSystolicBpWake")
            avgDiastolicBpWake = i("avgDiastolicBpWake")
            avgHeartRateWake = i("avgHeartRateWake")
            stdSystolicBpWake = i("stdSystolicBpWake")
            stdDiastolicBpWake = i("stdDiastolicBpWake")
            stdHeartRateWake = i("stdHeartRateWake")
            coefSystolicBpWake = d("coefSystolicBpWake")
            coefDiastolicBpWake = d("coefDiastolicBpWake")
            coefHeartRateWake = d("coefHeartRateWake")
            loadSystolicBpWake = d("loadSystolicBpWake")
            loadDiastolicBpWake = d("loadDiastolicBpWake")

            validCntSleep = i("validCntSleep")
            cntSleep = i("cntSleep")
            maxSystolicBpSleep = i("maxSystolicBpSleep")
            maxDiastolicBpSleep = i("maxDiastolicBpSleep")
            maxHeartRateSleep = i("maxHeartRateSleep")
            midSystolicBpSleep = i("midSystolicBpSleep")
            midDiastolicBpSleep = i("midDiastolicBpSleep")
            midHeartRateSleep = i("midHeartRateSleep")
            minSystolicBpSleep = i("minSystolicBpSleep")
            minDiastolicBpSleep = i("minDiastolicBpSleep")
            minHeartRateSleep = i("minHeartRateSleep")
            avgSystolicBpSleep = i("avgSystolicBpSleep")
            avgDiastolicBpSleep = i("avgDiastolicBpSleep")
            avgHeartRateSleep = i("avgHeartRateSleep")
            stdSystolicBpSleep = i("stdSystolicBpSleep")
            stdDiastolicBpSleep = i("stdDiastolicBpSleep")
            stdHeartRateSleep = i("stdHeartRateSleep")
            coefSystolicBpSleep = d("coefSystolicBpSleep")
            coefDiastolicBpSleep = d("coefDiastolicBpSleep")
            coefHeartRateSleep = d("coefHeartRateSleep")
            loadSystolicBpSleep = d("loadSystolicBpSleep")
            loadDiastolicBpSleep = d("loadDiastolicBpSleep")

            validCntWakeTwo = i("validCntWakeTwo")
            cntWakeTwo = i("cntWakeTwo")
            maxSystolicBpWakeTwo = i("maxSystolicBpWakeTwo")
            maxDiastolicBpWakeTwo = i("maxDiastolicBpWakeTwo")
            maxHeartRateWakeTwo = i("maxHeartRateWakeTwo")
            midSystolicBpWakeTwo = i("midSystolicBpWakeTwo")
            midDiastolicBpWakeTwo = i("midDiastolicBpWakeTwo")
            midHeartRateWakeTwo = i("midHeartRateWakeTwo")
            minSystolicBpWakeTwo = i("minSystolicBpWakeTwo")
            minDiastolicBpWakeTwo = i("minDiastolicBpWakeTwo")
            minHeartRateWakeTwo = i("minHeartRateWakeTwo")
            avgSystolicBpWakeTwo = i("avgSystolicBpWakeTwo")
            avgDiastolicBpWakeTwo = i("avgDiastolicBpWakeTwo")
            avgHeartRateWakeTwo = i("avgHeartRateWakeTwo")
            stdSystolicBpWakeTwo = i("stdSystolicBpWakeTwo")
            stdDiastolicBpWakeTwo = i("stdDiastolicBpWakeTwo")
            stdHeartRateWakeTwo = i("stdHeartRateWakeTwo")
            coefSystolicBpWakeTwo = d("coefSystolicBpWakeTwo")
            coefDiastolicBpWakeTwo = d("coefDiastolicBpWakeTwo")
            coefHeartRateWakeTwo = d("coefHeartRateWakeTwo")

            extendData = f.getString("extendData")
        }.build()
    }

    private fun sampleSetDefinition(
        key: String,
        dataTypeSuffix: String,
        defaultTopic: String,
        enabledByDefault: Boolean = true,
        // Huawei's polymerize API rejects a groupByTime-aggregated query for at least some data
        // types (confirmed live: "com.huawei.resting_calories does not support the query mode,
        // please use dailyPolymerize API") - the day-aggregated ("*.statistics") variant of every
        // data type must go through the dedicated sampleSet:dailyPolymerize endpoint instead.
        // Likewise, "*.total" data types are never valid *request* dataTypeNames (confirmed live:
        // "no default dataCollector found for: com.huawei.continuous.steps.total") - Huawei's own
        // dailyPolymerize example queries the "*.delta" data type and gets a "*.total"-labelled
        // response back, so a "*.total" route must override [queryDataTypeSuffix] to name its
        // sibling raw/delta data type instead.
        queryDataTypeSuffix: String = dataTypeSuffix.removeSuffix(".statistics"),
        useDailyPolymerize: Boolean = dataTypeSuffix.endsWith(".statistics"),
        buildRecord: (
            fields: FieldValues,
            startTime: Instant,
            endTime: Instant?,
            timeReceived: Instant,
        ) -> SpecificRecord?,
    ): HuaweiRouteDefinition = HuaweiRouteDefinition(
        key,
        defaultTopic,
        enabledByDefault,
    ) { repo, topic, apiUrl ->
        val rawDataTypeName = VENDOR_PREFIX + queryDataTypeSuffix
        if (useDailyPolymerize) {
            HuaweiDailyPolymerizeRoute(
                userRepository = repo,
                dataTypeName = rawDataTypeName,
                topic = topic,
                apiUrl = apiUrl,
                buildRecord = buildRecord,
            )
        } else {
            HuaweiSampleSetRoute(
                userRepository = repo,
                dataTypeName = rawDataTypeName,
                topic = topic,
                apiUrl = apiUrl,
                buildRecord = buildRecord,
            )
        }
    }

    /**
     * ECG voltage data of all measurement detail points associated with an ECG record: a single
     * point's `voltage_datas` string as-is, or a JSON array of each point's value when there are
     * several.
     */
    private fun List<FieldValues>.voltageData(): String? {
        val segments = mapNotNull { it.getString("voltage_datas") }
        return when (segments.size) {
            0 -> null
            1 -> segments.single()
            else -> MAPPER.writeValueAsString(segments)
        }
    }

    private fun healthRecordDefinition(
        key: String,
        dataTypeName: String,
        defaultTopic: String,
        subDataTypes: List<String> = emptyList(),
        buildRecord: (
            fields: FieldValues,
            startTime: Instant,
            endTime: Instant?,
            timeReceived: Instant,
        ) -> SpecificRecord,
    ): HuaweiRouteDefinition = HuaweiRouteDefinition(key, defaultTopic) { repo, topic, apiUrl ->
        HuaweiHealthRecordRoute(
            userRepository = repo,
            dataTypeName = VENDOR_PREFIX + dataTypeName,
            topic = topic,
            apiUrl = apiUrl,
            subDataTypes = subDataTypes,
            buildRecord = buildRecord,
        )
    }
}
