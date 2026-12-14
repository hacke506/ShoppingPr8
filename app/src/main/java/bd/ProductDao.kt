package bd

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao : BaseDao<Product> {
    @Query("SELECT * FROM product ORDER BY id")
    suspend fun getAll(): List<Product>

    @Query("SELECT * FROM product WHERE id = :id")
    suspend fun getById(id: Long): Product?

    @Query(
        """
        SELECT * FROM product
        WHERE categoryId = :categoryId AND price > :minPrice
        ORDER BY id
        """
    )
    fun findAbovePriceInCategory(categoryId: Long, minPrice: Long): Flow<List<Product>>

    @Query("SELECT COALESCE(SUM(price * quantity), 0) FROM product")
    suspend fun getWarehouseValue(): Long

    @Query(
        """
        SELECT p.id AS productId, p.name AS productName, c.title AS categoryTitle
        FROM product AS p
        INNER JOIN category AS c ON c.id = p.categoryId
        WHERE p.categoryId = :categoryId
        ORDER BY p.id
        """
    )
    suspend fun getProductsWithCategory(categoryId: Long): List<ProductWithCategory>
}

data class ProductWithCategory(
    val productId: Long,
    val productName: String,
    val categoryTitle: String
)
