package com.salva.ivy.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkAlertDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(alert: WorkAlertEntity): Long

    @Query("SELECT * FROM work_alerts WHERE dedupeKey = :dedupeKey LIMIT 1")
    suspend fun findByDedupeKey(dedupeKey: String): WorkAlertEntity?

    @Query("SELECT * FROM work_alerts ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<WorkAlertEntity>>

    @Query("SELECT * FROM work_alerts ORDER BY timestampMillis DESC LIMIT 1")
    fun observeLatest(): Flow<WorkAlertEntity?>

    @Query("SELECT * FROM work_alerts WHERE id = :id")
    suspend fun getById(id: Long): WorkAlertEntity?

    @Update
    suspend fun update(alert: WorkAlertEntity)

    @Query("UPDATE work_alerts SET acknowledged = 1, acknowledgedAtMillis = :atMillis WHERE id = :id")
    suspend fun acknowledge(id: Long, atMillis: Long)

    @Query("SELECT * FROM work_alerts WHERE senderAddress = :address AND timestampMillis >= :since ORDER BY timestampMillis DESC LIMIT 1")
    suspend fun latestFrom(address: String, since: Long): WorkAlertEntity?

    @Query("SELECT * FROM work_alerts WHERE senderAddress = :address AND type = :type AND timestampMillis >= :since ORDER BY timestampMillis DESC LIMIT 1")
    suspend fun latestOfTypeFrom(address: String, type: com.salva.ivy.classifier.WorkType, since: Long): WorkAlertEntity?

    @Query("SELECT * FROM work_alerts WHERE type = 'SHIFT_OFFER' ORDER BY COALESCE(startMillis, timestampMillis) ASC")
    fun observeOffers(): Flow<List<WorkAlertEntity>>

    @Query("SELECT * FROM work_alerts WHERE contactId IS NOT NULL OR type = 'SHIFT_OFFER' ORDER BY timestampMillis DESC LIMIT 60")
    fun observeActivity(): Flow<List<WorkAlertEntity>>

    @Query("UPDATE work_alerts SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Query("UPDATE work_alerts SET status = :status, replyText = :text, repliedAtMillis = :at, acknowledged = 1, acknowledgedAtMillis = :at WHERE id = :id")
    suspend fun setReply(id: Long, status: String, text: String, at: Long)

    @Query("SELECT * FROM work_alerts WHERE senderAddress = :address AND type = 'SHIFT_OFFER' AND status IN ('OFFERED','REPLIED_YES','REPLIED_CUSTOM') AND timestampMillis >= :since ORDER BY CASE status WHEN 'REPLIED_YES' THEN 0 WHEN 'REPLIED_CUSTOM' THEN 1 ELSE 2 END, timestampMillis DESC LIMIT 1")
    suspend fun offerToConfirm(address: String, since: Long): WorkAlertEntity?

    @Query("SELECT * FROM work_alerts WHERE senderAddress = :address AND type = 'SHIFT_OFFER' AND status IN ('OFFERED','REPLIED_YES') AND timestampMillis >= :since ORDER BY timestampMillis DESC LIMIT 1")
    suspend fun openOfferFrom(address: String, since: Long): WorkAlertEntity?

    @Query("UPDATE work_alerts SET paid = :paid WHERE id = :id")
    suspend fun setPaid(id: Long, paid: Boolean)

    @Query("UPDATE work_alerts SET rate = :rate WHERE id = :id")
    suspend fun setRate(id: Long, rate: Double?)

    @Query("UPDATE work_alerts SET status = 'SCHEDULED', confirmedAtMillis = :at WHERE id = :id")
    suspend fun confirm(id: Long, at: Long)

    @Query("UPDATE work_alerts SET calendarAdded = 1 WHERE id = :id")
    suspend fun markCalendarAdded(id: Long)

    @Query("UPDATE work_alerts SET startMillis = :start, endMillis = :end, date = :date, time = :time WHERE id = :id")
    suspend fun reschedule(id: Long, start: Long?, end: Long?, date: String?, time: String?)

    @Query("SELECT * FROM work_alerts WHERE senderAddress = :address AND type = 'SHIFT_OFFER' AND status IN ('OFFERED','REPLIED_YES','REPLIED_CUSTOM','SCHEDULED') AND timestampMillis >= :since ORDER BY timestampMillis DESC LIMIT 1")
    suspend fun latestLiveOfferFrom(address: String, since: Long): WorkAlertEntity?

    @Query("SELECT * FROM work_alerts WHERE contactId = :contactId OR senderAddress = :address ORDER BY timestampMillis DESC")
    fun observeFrom(contactId: Long, address: String): Flow<List<WorkAlertEntity>>

    @Query("SELECT * FROM work_alerts WHERE id = :id")
    fun observeById(id: Long): Flow<WorkAlertEntity?>

    @Query("SELECT * FROM work_alerts WHERE type = 'SHIFT_OFFER' AND status = 'SCHEDULED' AND endMillis > :now ORDER BY startMillis ASC LIMIT 1")
    suspend fun nextScheduled(now: Long): WorkAlertEntity?

    @Query("SELECT acknowledged FROM work_alerts WHERE id = :id")
    suspend fun isAcknowledged(id: Long): Boolean?
}

@Dao
interface SenderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(sender: SenderEntity)

    @Query("SELECT * FROM senders WHERE address = :address")
    suspend fun get(address: String): SenderEntity?

    @Query("SELECT * FROM senders ORDER BY workMessageCount DESC")
    fun observeAll(): Flow<List<SenderEntity>>

    @Query("UPDATE senders SET classification = :classification WHERE address = :address")
    suspend fun setClassification(address: String, classification: com.salva.ivy.classifier.SenderClassification)

    @Query(
        "UPDATE senders SET totalMessageCount = totalMessageCount + 1, " +
            "workMessageCount = workMessageCount + :workIncrement WHERE address = :address"
    )
    suspend fun recordMessage(address: String, workIncrement: Int)
}

@Dao
interface FeedbackDao {
    @Insert
    suspend fun insert(feedback: FeedbackEntity)

    @Query("SELECT * FROM feedback ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<FeedbackEntity>>
}

@Dao
interface WatchedContactDao {
    @Query("SELECT * FROM watched_contacts ORDER BY name")
    fun observeAll(): Flow<List<WatchedContactEntity>>

    @Query("SELECT * FROM watched_contacts")
    suspend fun all(): List<WatchedContactEntity>

    @Insert
    suspend fun insert(c: WatchedContactEntity): Long

    @Update
    suspend fun update(c: WatchedContactEntity)

    @Query("DELETE FROM watched_contacts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM watched_contacts WHERE id = :id")
    suspend fun get(id: Long): WatchedContactEntity?

    @Query("SELECT COUNT(*) FROM watched_contacts")
    suspend fun count(): Int
}
