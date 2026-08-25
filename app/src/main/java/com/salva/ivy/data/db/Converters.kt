package com.salva.ivy.data.db

import androidx.room.TypeConverter
import com.salva.ivy.classifier.ConfidenceTier
import com.salva.ivy.classifier.SenderClassification
import com.salva.ivy.classifier.Urgency
import com.salva.ivy.classifier.WorkType

class Converters {
    @TypeConverter fun fromWorkType(v: WorkType): String = v.name
    @TypeConverter fun toWorkType(v: String): WorkType = WorkType.valueOf(v)

    @TypeConverter fun fromUrgency(v: Urgency): String = v.name
    @TypeConverter fun toUrgency(v: String): Urgency = Urgency.valueOf(v)

    @TypeConverter fun fromTier(v: ConfidenceTier): String = v.name
    @TypeConverter fun toTier(v: String): ConfidenceTier = ConfidenceTier.valueOf(v)

    @TypeConverter fun fromSenderClassification(v: SenderClassification): String = v.name
    @TypeConverter fun toSenderClassification(v: String): SenderClassification = SenderClassification.valueOf(v)
}
