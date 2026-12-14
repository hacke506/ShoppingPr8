package bd

import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

internal const val ROOM_LAB_TAG = "ROOM_LAB"

internal data class LabCommand(val text: String, val expectFailure: Boolean = false)

internal class Console(private val db: AppDatabase) {
    private val categories = db.categoryDao()
    private val products = db.productDao()
    private val aliases = mutableMapOf<String, Long>()
    private val whitespace = Regex("""\s+""")

    suspend fun run(script: List<LabCommand>) {
        aliases.clear()
        var unexpected = 0

        for (command in script) {
            Log.d(ROOM_LAB_TAG, "> ${command.text}")
            val failure = try {
                execute(command.text)
                null
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                error
            }

            when {
                failure != null && command.expectFailure ->
                    Log.d(ROOM_LAB_TAG, "Ожидаемая ошибка: ${failure.message}")
                failure != null -> {
                    Log.e(ROOM_LAB_TAG, "Ошибка: ${failure.message}", failure)
                    unexpected++
                }
                command.expectFailure -> {
                    Log.e(ROOM_LAB_TAG, "Команда должна была завершиться ошибкой")
                    unexpected++
                }
            }
        }

        check(unexpected == 0) { "Неожиданные результаты команд: $unexpected" }
        Log.d(ROOM_LAB_TAG, "Сценарий пройден: ${script.size} команд")
    }

    private suspend fun execute(line: String) {
        val (command, arguments) = firstAndRest(line)
        when (command) {
            "add" -> add(arguments)
            "addmany" -> addMany(arguments)
            "update" -> update(arguments)
            "delete" -> delete(arguments)
            "list" -> list(arguments)
            "find" -> {
                val parts = arguments.split(whitespace)
                require(parts.size == 2) { "Формат: find <категория> <цена в копейках>" }
                val matching = products.findAbovePriceInCategory(id(parts[0]), price(parts[1])).first()
                printRows(matching.map { it.summary() })
            }
            "stat" -> {
                require(arguments.isEmpty()) { "Команда stat не принимает аргументы" }
                Log.d(ROOM_LAB_TAG, "Стоимость склада: ${products.getWarehouseValue()} коп.")
            }
            "join" -> {
                val rows = products.getProductsWithCategory(id(arguments))
                printRows(rows.map { "${it.productId} | ${it.productName} | ${it.categoryTitle}" })
            }
            else -> error("Неизвестная команда: $command")
        }
    }

    private suspend fun add(arguments: String) {
        val (table, rest) = firstAndRest(arguments)
        val (first, remaining) = firstAndRest(rest)
        val alias = first.takeIf { it.startsWith("@") }
        val fields = if (alias == null) rest else remaining
        if (alias != null) {
            require(alias.length > 1 && alias !in aliases) { "Недопустимый псевдоним: $alias" }
        }
        val insertedId = when (table) {
            "category" -> categories.insert(Category(title = title(fields)))
            "product" -> products.insert(parseProduct(fields))
            else -> error("Неизвестная таблица: $table")
        }
        if (alias != null) aliases[alias] = insertedId
        Log.d(ROOM_LAB_TAG, "Добавлена запись $table с ID $insertedId")
    }

    private suspend fun addMany(arguments: String) {
        val rows = arguments.split(';').map { parseProduct(it.trim()) }
        val insertedIds = db.withTransaction { products.insertAll(rows) }
        Log.d(ROOM_LAB_TAG, "В транзакции добавлено товаров: ${insertedIds.size}")
    }

    private suspend fun update(arguments: String) {
        val (table, rest) = firstAndRest(arguments)
        val (recordId, fields) = firstAndRest(rest)
        val key = id(recordId)
        val changed = when (table) {
            "category" -> categories.update(Category(id = key, title = title(fields)))
            "product" -> products.update(parseProduct(fields).copy(id = key))
            else -> error("Неизвестная таблица: $table")
        }
        check(changed == 1) { "Запись $table с ID $key не найдена" }
        Log.d(ROOM_LAB_TAG, "Обновлена запись $table с ID $key")
    }

    private suspend fun delete(arguments: String) {
        val (table, recordId) = firstAndRest(arguments)
        val key = id(recordId)
        val deleted = when (table) {
            "category" -> categories.getById(key)?.let { categories.delete(it) }
            "product" -> products.getById(key)?.let { products.delete(it) }
            else -> error("Неизвестная таблица: $table")
        }
        check(deleted == 1) { "Запись $table с ID $key не найдена" }
        Log.d(ROOM_LAB_TAG, "Удалена запись $table с ID $key")
    }

    private suspend fun list(arguments: String) {
        val categoryId = arguments.takeIf { it.isNotEmpty() }?.let(::id)
        if (categoryId == null) {
            Log.d(ROOM_LAB_TAG, "Категории")
            printRows(categories.getAll().map { "${it.id} | ${it.title}" })
        }
        Log.d(ROOM_LAB_TAG, "Товары")
        printRows(
            products.getAll()
                .filter { categoryId == null || it.categoryId == categoryId }
                .sortedBy { it.id }
                .map { it.summary() }
        )
    }

    private fun parseProduct(fields: String): Product {
        val parts = fields.split(whitespace, limit = 5)
        require(parts.size == 5) { "Формат товара: <категория> <цена> <количество> <PIECE|PACK> <имя>" }
        val quantity = parts[2].toIntOrNull()
        require(quantity != null && quantity >= 0) { "Количество должно быть целым числом от 0" }
        return Product(
            categoryId = id(parts[0]),
            name = title(parts[4]),
            price = price(parts[1]),
            quantity = quantity,
            unit = ProductUnit.valueOf(parts[3].uppercase())
        )
    }

    private fun firstAndRest(value: String): Pair<String, String> {
        val parts = value.trim().split(whitespace, limit = 2)
        return parts.first() to parts.getOrElse(1) { "" }
    }

    private fun id(value: String): Long =
        aliases[value] ?: value.toLongOrNull()?.takeIf { it > 0 }
        ?: error("Некорректный ID или неизвестный псевдоним: $value")

    private fun price(value: String): Long =
        value.toLongOrNull()?.takeIf { it >= 0 }
        ?: error("Цена должна быть целым числом копеек от 0")

    private fun title(value: String): String {
        require(value.isNotBlank()) { "Имя не может быть пустым" }
        return value
    }

    private fun Product.summary(): String =
        "$id | $name | $price коп. | $quantity | $unit | категория $categoryId"

    private fun printRows(rows: List<String>) {
        if (rows.isEmpty()) Log.d(ROOM_LAB_TAG, "Записи не найдены")
        rows.forEach { Log.d(ROOM_LAB_TAG, it) }
    }
}
