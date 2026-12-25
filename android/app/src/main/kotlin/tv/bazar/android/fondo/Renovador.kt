package tv.bazar.android.fondo

const val HORAS_AVISO = 168            // 7 días
const val DIAS_PARA_AVISAR_FALLO = 2   // días con fallos temporales antes de avisar
const val PERIODO_SESION_H = 72L

sealed interface Renovada {
    data class Bien(val horas: Int?) : Renovada
    data class Temporal(val motivo: MotivoTemporal) : Renovada
    /** LG ya no reconoce el código: hay que volver a leerlo en la tele. No se reintenta. */
    data object Rechazada : Renovada
    data object SinCodigo : Renovada
}

class Renovador(private val ajustes: Ajustes, private val pasarela: PasarelaLg, private val reloj: Reloj, private val avisador: Avisador) {
    /** Lo que queda según lo último que se supo. */
    fun quedan(): Int? = ajustes.estado.value.quedan(reloj.ahora())

    /**
     * Renueva y consulta. [definitivo] = false cuando WorkManager va a reintentar: un fallo temporal entonces no cuenta ni avisa.
     * Si ya consta que LG rechazó el código, no insiste hasta que se lea otro.
     */
    suspend fun renueva(definitivo: Boolean = true): Renovada {
        val c = ajustes.codigo()
        val ahora = reloj.ahora()
        if (c == null) { ajustes.anotaSesion(Resultado.SIN_CODIGO, ahora); return Renovada.SinCodigo }
        if (ajustes.rechazada()) return Renovada.Rechazada
        return when (val r = pasarela.renueva(c)) {
            is RespuestaLg.Rechazada -> rechazo(ahora)
            is RespuestaLg.Temporal -> if (!definitivo) Renovada.Temporal(r.motivo) else fallo(r.motivo, ahora)
            is RespuestaLg.Bien -> {
                // Qué queda: si la consulta falla, la renovación ya está hecha; se apunta sin la cuenta
                val h = (pasarela.consulta(c) as? RespuestaLg.Bien)?.horas
                ajustes.anotaSesion(Resultado.BIEN, ahora, h)
                if ((h ?: Int.MAX_VALUE) >= HORAS_AVISO) { ajustes.avisa("sesion", null); avisador.quita(Canal.SESION) }
                revisaPoca()
                Renovada.Bien(h)
            }
        }
    }

    private fun rechazo(ahora: Long): Renovada {
        ajustes.anotaSesion(Resultado.RECHAZADA, ahora)
        aviso("rechazada", Aviso(TipoAviso.SESION_RECHAZADA))
        return Renovada.Rechazada
    }

    private fun fallo(m: MotivoTemporal, ahora: Long): Renovada {
        ajustes.anotaSesion(Resultado.TEMPORAL, ahora)
        if (ahora - ajustes.primerFallo() >= DIAS_PARA_AVISAR_FALLO * 86_400_000L) aviso("fallos", Aviso(TipoAviso.SESION_FALLA))
        revisaPoca()
        return Renovada.Temporal(m)
    }

    /** Menos de 7 días según la última cuenta conocida, aunque ahora no se pueda renovar. */
    fun revisaPoca() { val h = ajustes.estado.value.quedan(reloj.ahora()) ?: return; if (h < HORAS_AVISO) aviso("poca", Aviso(TipoAviso.SESION_POCA, (h + 23) / 24)) }

    /** Una sola vez por motivo: la misma [clave] no vuelve a sonar hasta que algo se arregle. */
    private fun aviso(clave: String, a: Aviso) {
        if (ajustes.avisado("sesion") == clave) return
        // «rechazada» manda sobre «fallos», y «poca» no pisa a ninguna de las dos
        if (clave == "poca" && ajustes.avisado("sesion") != null) return
        ajustes.avisa("sesion", clave); avisador.avisa(a)
    }

    /** Guarda el código leído de la tele y deja de considerarlo rechazado. */
    suspend fun leeCodigo(acceso: AccesoTele, ip: String, clave: String? = null) {
        val c = Codigo.de(acceso.leeSesion(ip, clave)) ?: throw FalloAcceso(MotivoAcceso.SIN_CODIGO)
        ajustes.guardaCodigo(c); ajustes.avisa("sesion", null); avisador.quita(Canal.SESION)
    }
}
