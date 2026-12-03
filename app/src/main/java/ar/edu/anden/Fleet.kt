package ar.edu.anden

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET

data class Robot(val id: String, val sector: String, val battery: Int)

/** Ronda recibida que no cumple las reglas: se rechaza completa y no se guarda. */
class InvalidRoundException(reason: String) : Exception(reason)

/**
 * La respuesta de la API es una entrada externa: se valida antes de tocar SQLite.
 * Gson no respeta la nulabilidad de Kotlin, por eso se revisan también los nulos.
 * Una ronda vacía es válida.
 */
object RoundValidator {
    fun check(rows: List<Robot>?) {
        if (rows == null) throw InvalidRoundException("la respuesta no contiene una lista de unidades")
        val seen = mutableSetOf<String>()
        rows.forEachIndexed { index, robot ->
            @Suppress("SENSELESS_COMPARISON")
            if (robot == null || robot.id == null || robot.id.isBlank())
                throw InvalidRoundException("la unidad #${index + 1} no tiene id")
            @Suppress("SENSELESS_COMPARISON")
            if (robot.sector == null) throw InvalidRoundException("${robot.id} no informa sector")
            if (robot.battery !in 0..100)
                throw InvalidRoundException("${robot.id} informa batería ${robot.battery} % (fuera de 0..100)")
            if (!seen.add(robot.id)) throw InvalidRoundException("${robot.id} aparece repetido")
        }
    }
}

interface FleetApi {
    @GET("fleet") suspend fun read(): List<Robot>?
}

class FleetStore(context: Context) : SQLiteOpenHelper(context, "anden.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE fleet(id TEXT PRIMARY KEY, sector TEXT NOT NULL, battery INTEGER NOT NULL)")
        db.execSQL("INSERT INTO fleet VALUES ('DEMO-01','Taller (muestra)',68)")
        createReviewed(db)
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createReviewed(db)
    }

    // Tabla aparte de fleet: replace() no la toca, así la marca sobrevive a cada actualización.
    private fun createReviewed(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS reviewed(id TEXT PRIMARY KEY)")

    fun reviewed(): Set<String> = readableDatabase.rawQuery("SELECT id FROM reviewed", null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    // Idempotente: marcar dos veces deja una sola fila.
    fun markReviewed(id: String) {
        writableDatabase.execSQL("INSERT OR IGNORE INTO reviewed(id) VALUES (?)", arrayOf(id))
    }

    fun read(): List<Robot> = readableDatabase.rawQuery(
        "SELECT id,sector,battery FROM fleet ORDER BY id", null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(Robot(cursor.getString(0), cursor.getString(1), cursor.getInt(2)))
        }
    }

    fun replace(rows: List<Robot>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("fleet", null, null)
            rows.forEach { robot ->
                val values = ContentValues().apply {
                    put("id", robot.id)
                    put("sector", robot.sector)
                    put("battery", robot.battery)
                }
                db.insertOrThrow("fleet", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}

class FleetRepository(context: Context) {
    private val store = FleetStore(context)
    private val api = Retrofit.Builder().baseUrl("http://localhost:8765/")
        .addConverterFactory(GsonConverterFactory.create()).build().create(FleetApi::class.java)

    fun local() = store.read()
    fun reviewed() = store.reviewed()
    fun markReviewed(id: String) = store.markReviewed(id)
    /** Solo una ronda válida reemplaza la copia local; si no, queda la última válida. */
    suspend fun refresh(): List<Robot> {
        val rows = api.read()
        RoundValidator.check(rows)
        store.replace(rows!!)
        return local()
    }
    fun close() = store.close()
}
