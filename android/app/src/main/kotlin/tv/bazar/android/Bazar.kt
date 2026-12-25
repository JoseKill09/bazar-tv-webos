package tv.bazar.android

import android.app.Application
import tv.bazar.android.fondo.Fondo

/** Aquí se registra lo que los trabajos del sistema necesitan aunque el proceso nazca solo para ellos (sin pantalla). Sin crear nada hasta que haga falta. */
class Bazar : Application() {
    override fun onCreate() {
        super.onCreate()
        Informe.vigila(this)
        Fondo.registra { c -> Piezas.de(c).fondo }
    }
}
