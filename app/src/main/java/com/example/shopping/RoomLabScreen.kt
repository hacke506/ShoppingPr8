package com.example.shopping

import android.app.Application
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import bd.AppDatabase
import bd.Console
import bd.ROOM_LAB_TAG
import bd.compareProductSearch
import bd.shoppingScript
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class RoomLabState(val busy: Boolean, val message: String)

internal class RoomLabViewModel(private val application: Application) :
    AndroidViewModel(application) {
    private val status = MutableStateFlow(RoomLabState(false, ""))
    val state = status.asStateFlow()

    init {
        start("Открываю учебную базу…") { db ->
            db.categoryDao().getAll()
            "База открыта. Сделай снимок Database Inspector перед запуском сценария."
        }
    }

    fun runScenario() {
        start("Выполняю сценарий Room…") { db ->
            Console(db).run(shoppingScript)
            val products = db.productDao().getAll()
            check(products.none { it.name == "Откат" }) { "Массовая вставка не откатилась" }
            check(products.none { it.name == "Каскадная проверка" }) { "Каскадное удаление не сработало" }
            "Сценарий выполнен. Результаты в Logcat по тегу ROOM_LAB."
        }
    }

    fun runBenchmark() {
        start("Сравниваю поиск Kotlin и SQL…", ::compareProductSearch)
    }

    private fun start(message: String, work: suspend (AppDatabase) -> String) {
        if (status.value.busy) return
        status.value = RoomLabState(true, message)

        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { work(AppDatabase.getInstance(application)) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(ROOM_LAB_TAG, "Проверка завершилась ошибкой", error)
                "Ошибка: ${error.message ?: error.javaClass.simpleName}"
            }
            Log.d(ROOM_LAB_TAG, result)
            status.value = RoomLabState(false, result)
        }
    }
}

@Composable
internal fun RoomLabScreen(lab: RoomLabViewModel, modifier: Modifier = Modifier) {
    val state by lab.state.collectAsState()

    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Практическая работа Room", style = MaterialTheme.typography.headlineSmall)
        Button(onClick = lab::runScenario, enabled = !state.busy) {
            Text("Запустить сценарий")
        }
        Button(onClick = lab::runBenchmark, enabled = !state.busy) {
            Text("Сравнить поиск")
        }
        Text(state.message)
    }
}
