package tv.bazar.android.listas

import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import tv.bazar.android.tienda.Tienda

/** Las listas de gestión; cada una vive en su archivo. */
@Composable fun Actualizar(tienda: Tienda, margen: PaddingValues, alAbrir: (id: String) -> Unit) = PantallaActualizar(tienda, margen, alAbrir)
@Composable fun MisApps(tienda: Tienda, margen: PaddingValues, alAbrir: (id: String) -> Unit) = PantallaMisApps(tienda, margen, alAbrir)
@Composable fun InstalarIpk(tienda: Tienda, margen: PaddingValues, entrante: Uri? = null, alConsumir: () -> Unit = {}) = PantallaIpk(tienda, margen, entrante, alConsumir)
@Composable fun Historial(tienda: Tienda, margen: PaddingValues) = PantallaHistorial(tienda, margen)
@Composable fun Repositorios(tienda: Tienda, margen: PaddingValues) = PantallaRepos(tienda, margen)
