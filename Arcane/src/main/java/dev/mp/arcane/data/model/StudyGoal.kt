package dev.mp.arcane.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.DayOfWeek

/**
 * Serializer for Set<DayOfWeek> — stores day names as a list of strings
 * (e.g. ["MONDAY", "WEDNESDAY", "FRIDAY"]).
 */
object DayOfWeekSetSerializer : KSerializer<Set<DayOfWeek>> {
    private val delegateSerializer = ListSerializer(String.serializer())

    override val descriptor: SerialDescriptor = delegateSerializer.descriptor

    override fun serialize(encoder: Encoder, value: Set<DayOfWeek>) {
        encoder.encodeSerializableValue(delegateSerializer, value.map { it.name })
    }

    override fun deserialize(decoder: Decoder): Set<DayOfWeek> {
        return decoder.decodeSerializableValue(delegateSerializer)
            .map { DayOfWeek.valueOf(it) }
            .toSet()
    }
}

@Serializable
data class StudyGoal(
    val name: String,
    val requiredMinutesPerDay: Int,
    @Serializable(with = DayOfWeekSetSerializer::class)
    val selectedDays: Set<DayOfWeek>,
    val startDate: Long,
    val endDate: Long
)
