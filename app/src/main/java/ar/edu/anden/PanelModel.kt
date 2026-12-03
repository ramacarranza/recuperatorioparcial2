package ar.edu.anden

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo que ve la pantalla: se calcula siempre a partir del estado de origen del modelo. */
data class PanelState(
    val rows: List<Robot> = emptyList(),
    val lowOnly: Boolean = false,
    val detail: Robot? = null,
    val busy: Boolean = false,
    val status: String = ""
)

private data class Io(val busy: Boolean = false, val status: String = "")

class PanelModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = FleetRepository(app)

    // Estado de origen: la flota completa vigente, el id de la unidad abierta y el filtro.
    private val fleet = MutableStateFlow<List<Robot>>(emptyList())
    private val selectedId = saved.getStateFlow<String?>(SELECTED, null)
    private val lowOnly = saved.getStateFlow(LOW_ONLY, false)
    private val io = MutableStateFlow(Io())

    // La ficha se busca por id en la flota completa: nunca queda una copia vieja
    // y el filtro solo cambia la lista, no la ficha.
    val state: StateFlow<PanelState> = combine(fleet, selectedId, lowOnly, io) { robots, id, low, io ->
        PanelState(
            rows = if (low) robots.filter { it.battery < LOW_BATTERY } else robots,
            lowOnly = low,
            detail = robots.find { it.id == id },
            busy = io.busy,
            status = io.status
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PanelState())

    init { load(false) }

    fun inspect(robot: Robot) { saved[SELECTED] = robot.id }
    fun closeDetail() { saved[SELECTED] = null }
    fun setLowOnly(enabled: Boolean) { saved[LOW_ONLY] = enabled }

    fun load(remote: Boolean) {
        if (io.value.busy) return
        io.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) { if (remote) repo.refresh() else repo.local() }
                fleet.value = rows
                // Si la unidad seleccionada ya no está en la ronda, se cierra su ficha.
                val id = selectedId.value
                if (id != null && rows.none { it.id == id }) saved[SELECTED] = null
                io.update { it.copy(status = if (remote) "Actualización recibida" else "Copia local") }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                io.update { it.copy(status = "Lectura fallida. Podés reintentar.") }
            } finally {
                io.update { it.copy(busy = false) }
            }
        }
    }

    override fun onCleared() { repo.close() }

    private companion object {
        const val SELECTED = "selectedId"
        const val LOW_ONLY = "lowOnly"
        const val LOW_BATTERY = 30
    }
}
