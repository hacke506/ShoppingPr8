package bd

import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.system.measureTimeMillis

private const val BENCHMARK_PRODUCT_COUNT = 1_200
private const val BENCHMARK_MIN_PRICE = 10_000L

internal val shoppingScript = listOf(
    LabCommand("list"),
    LabCommand("add category @drinks Напитки"),
    LabCommand("add category @snacks Закуски"),
    LabCommand("add product @juice @drinks 12990 3 PIECE Яблочный сок"),
    LabCommand("add product @chips @snacks 9000 2 PACK Чипсы"),
    LabCommand("addmany @drinks 10000 4 PIECE Вода; @drinks 15100 2 PACK Чай"),
    LabCommand("list @drinks"),
    LabCommand("find @drinks 10000"),
    LabCommand("stat"),
    LabCommand("join @drinks"),
    LabCommand("update product @juice @drinks 13990 5 PIECE Яблочный сок"),
    LabCommand("update category @snacks Снэки"),
    LabCommand("join @snacks"),
    LabCommand("delete product @chips"),
    LabCommand("delete product 9223372036854775807", expectFailure = true),
    LabCommand("add category", expectFailure = true),
    LabCommand(
        "addmany @drinks 500 1 PIECE Откат; 9223372036854775807 500 1 PIECE Ошибка",
        expectFailure = true
    ),
    LabCommand("list @drinks"),
    LabCommand("add category @temporary Временная"),
    LabCommand("add product @temporary 100 1 PIECE Каскадная проверка"),
    LabCommand("delete category @temporary"),
    LabCommand("list @temporary"),
    LabCommand("stat")
)

internal suspend fun compareProductSearch(db: AppDatabase): String {
    val categories = db.categoryDao()
    val products = db.productDao()

    val category = db.withTransaction {
        val id = categories.insert(Category(title = "Замер"))
        products.insertAll(
            List(BENCHMARK_PRODUCT_COUNT) { index ->
                Product(
                    categoryId = id,
                    name = "Тестовый товар ${index + 1}",
                    price = 9_000L + index * 10L,
                    quantity = 1
                )
            }
        )
        check(products.getAll().size >= BENCHMARK_PRODUCT_COUNT)
        Category(id = id, title = "Замер")
    }

    try {
        suspend fun kotlinSearch(): List<Long> = products.getAll()
            .filter { it.categoryId == category.id && it.price > BENCHMARK_MIN_PRICE }
            .map { it.id }

        suspend fun sqlSearch(): List<Long> = products
            .findAbovePriceInCategory(category.id, BENCHMARK_MIN_PRICE)
            .first()
            .map { it.id }

        val expected = kotlinSearch()
        check(expected.isNotEmpty() && expected == sqlSearch()) { "Результаты поиска различаются" }

        val kotlinTimes = mutableListOf<Long>()
        val sqlTimes = mutableListOf<Long>()
        repeat(5) { index ->
            if (index % 2 == 0) {
                kotlinTimes += measureTimeMillis { check(kotlinSearch() == expected) }
                sqlTimes += measureTimeMillis { check(sqlSearch() == expected) }
            } else {
                sqlTimes += measureTimeMillis { check(sqlSearch() == expected) }
                kotlinTimes += measureTimeMillis { check(kotlinSearch() == expected) }
            }
        }

        val kotlinMedian = kotlinTimes.sorted()[2]
        val sqlMedian = sqlTimes.sorted()[2]
        val conclusion = when {
            sqlMedian < kotlinMedian -> "На этих данных SQL быстрее"
            sqlMedian > kotlinMedian -> "На этих данных фильтрация Kotlin быстрее"
            else -> "На этих данных медианы совпали"
        }
        Log.d(ROOM_LAB_TAG, "Замеры Kotlin: $kotlinTimes мс. Замеры SQL: $sqlTimes мс.")
        return "Тестовых товаров: $BENCHMARK_PRODUCT_COUNT. Совпало: ${expected.size}. " +
            "Медиана Kotlin: $kotlinMedian мс. Медиана SQL: $sqlMedian мс. $conclusion."
    } finally {
        withContext(NonCancellable) {
            categories.delete(category)
        }
    }
}
