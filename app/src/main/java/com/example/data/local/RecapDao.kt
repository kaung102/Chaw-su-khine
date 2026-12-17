package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecapDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    fun observeProject(projectId: Long): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    suspend fun getProject(projectId: Long): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: Long)

    @Query("SELECT * FROM segments WHERE projectId = :projectId ORDER BY orderIndex ASC")
    fun observeSegments(projectId: Long): Flow<List<SegmentEntity>>

    @Query("SELECT * FROM segments WHERE projectId = :projectId ORDER BY orderIndex ASC")
    suspend fun getSegments(projectId: Long): List<SegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegments(segments: List<SegmentEntity>)

    @Update
    suspend fun updateSegment(segment: SegmentEntity)

    @Query("DELETE FROM segments WHERE projectId = :projectId")
    suspend fun deleteSegmentsForProject(projectId: Long)

    @Query("DELETE FROM segments WHERE id = :segmentId")
    suspend fun deleteSegmentById(segmentId: Long)

    @Query("SELECT projectId, COUNT(*) as count FROM segments GROUP BY projectId")
    fun observeSegmentCounts(): Flow<List<ProjectSegmentCount>>
}

data class ProjectSegmentCount(
    val projectId: Long,
    val count: Int,
)
