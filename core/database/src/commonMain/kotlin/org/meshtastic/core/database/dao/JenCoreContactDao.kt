/*
 * Copyright (c) 2026 Jentastic contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.meshtastic.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow
import org.meshtastic.core.database.entity.JenCoreContact

@Dao
interface JenCoreContactDao {
    /**
     * Insert-or-replace rather than `@Upsert`: every column is rewritten by each ADVERT and nothing references this
     * table, so replacing the row is equivalent, and it does not depend on Room recognising the platform's
     * unique-constraint error inside the surrounding transaction (the `@Upsert` form failed on the Android host).
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(contact: JenCoreContact)

    @Query("SELECT * FROM jencore_contact ORDER BY last_heard DESC")
    fun observeContacts(): Flow<List<JenCoreContact>>

    /** Deletes everything but the [keep] most recently heard contacts. */
    @Query(
        """
        DELETE FROM jencore_contact
        WHERE public_key NOT IN (
            SELECT public_key FROM jencore_contact ORDER BY last_heard DESC, public_key LIMIT :keep
        )
        """,
    )
    suspend fun trimToNewest(keep: Int)

    /** Stores [contact] and prunes the table to [keep] rows in one transaction, so it can never grow unbounded. */
    @Transaction
    suspend fun upsertAndTrim(contact: JenCoreContact, keep: Int) {
        upsert(contact)
        trimToNewest(keep)
    }

    @Query("DELETE FROM jencore_contact")
    suspend fun deleteAll()
}
