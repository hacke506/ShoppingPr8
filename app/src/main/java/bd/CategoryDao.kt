package bd

import androidx.room.Dao
import androidx.room.Query

@Dao
interface CategoryDao : BaseDao<Category> {
    @Query("SELECT * FROM category ORDER BY id")
    suspend fun getAll(): List<Category>

    @Query("SELECT * FROM category WHERE id = :id")
    suspend fun getById(id: Long): Category?
}
