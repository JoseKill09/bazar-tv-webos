'use strict';
// Idiomas de la interfaz. La clave es el texto en español; los espacios de los extremos se conservan.
// El idioma es el de la tele o el teléfono, salvo que se elija otro en Ajustes.
const IDIOMAS = [['es', 'Español'], ['en', 'English'], ['it', 'Italiano'], ['fr', 'Français']];
const LOCALES = { es: 'es-ES', en: 'en-GB', it: 'it-IT', fr: 'fr-FR' };
const ELEGIDO = (() => { try { return localStorage.getItem('bazar.idioma') || ''; } catch (e) { return ''; } })();
const IDIOMA = (() => { const i = ELEGIDO || String(navigator.language || 'es').slice(0, 2).toLowerCase(); return LOCALES[i] ? i : 'en'; })();
const LOCALE = LOCALES[IDIOMA];
const TEXTOS = new Map();
if (IDIOMA !== 'es') for (const l of `
Buscar|Search|Cerca|Rechercher
Inicio|Home|Home|Accueil
Catálogo|Catalogue|Catalogo|Catalogue
Actualizaciones|Updates|Aggiornamenti|Mises à jour
Mis apps|My apps|Le mie app|Mes applis
Ajustes|Settings|Impostazioni|Réglages
App sin nombre|Unnamed app|App senza nome|Appli sans nom
En cola|Queued|In coda|En attente
Descargando|Downloading|Download in corso|Téléchargement
Comprobando el archivo|Checking the file|Verifica del file|Vérification du fichier
Instalando|Installing|Installazione|Installation
Desinstalando|Uninstalling|Disinstallazione|Désinstallation
Trabajando|Working|In corso|En cours
Actualizar|Update|Aggiorna|Mettre à jour
Instalada|Installed|Installata|Installée
No compatible|Not compatible|Non compatibile|Non compatible
Ver todas|See all|Vedi tutte|Tout voir
app|app|app|appli
apps|apps|app|applis
La tienda no responde|The store is not responding|Il negozio non risponde|La boutique ne répond pas
Reintentar ahora|Retry now|Riprova ora|Réessayer
Preparando la tienda…|Getting the store ready…|Preparazione del negozio…|Préparation de la boutique…
Descargando el catálogo de los repositorios…|Downloading the repository catalogue…|Scaricamento del catalogo dai repository…|Téléchargement du catalogue des dépôts…
No hay apps que enseñar|No apps to show|Nessuna app da mostrare|Aucune appli à afficher
No se pudo leer ningún repositorio, o están todos apagados. Comprueba que la tele tiene internet y vuelve a intentarlo.|No repository could be read, or they are all off. Check the TV's internet connection and try again.|Impossibile leggere i repository, oppure sono tutti disattivati. Controlla la connessione della TV e riprova.|Aucun dépôt lisible, ou tous sont désactivés. Vérifiez la connexion internet de la télé et réessayez.
Reintentar|Retry|Riprova|Réessayer
Ver repositorios|See repositories|Vedi repository|Voir les dépôts
Esta app ya no está en el catálogo|This app is no longer in the catalogue|Questa app non è più nel catalogo|Cette appli n'est plus au catalogue
instalada|installed|installata|installée
instaladas|installed|installate|installées
más|more|altre|de plus
Conectando…|Connecting…|Connessione…|Connexion…
Sin conexión con el servicio. Reintentando…|No connection to the service. Retrying…|Nessuna connessione al servizio. Nuovo tentativo…|Service injoignable. Nouvel essai…
Actualizando el catálogo…|Updating the catalogue…|Aggiornamento del catalogo…|Mise à jour du catalogue…
Catálogo actualizado|Catalogue updated|Catalogo aggiornato|Catalogue mis à jour
Aceptar|Select|Conferma|Valider
Salir del campo|Leave field|Esci dal campo|Quitter le champ
Cambiar|Change|Cambia|Changer
Leer|Read|Leggi|Lire
Escribir|Type|Scrivi|Écrire
Elegir|Choose|Scegli|Choisir
Ver ficha|Details|Scheda|Fiche
Atrás|Back|Indietro|Retour
Cerrar|Close|Chiudi|Fermer
Volver|Back|Indietro|Retour
Salir|Exit|Esci|Quitter
Ir a Inicio|Go to Home|Vai alla Home|Aller à l'accueil
Ficha|Details|Scheda|Fiche
Destacada anterior|Previous featured|In evidenza precedente|Précédente à la une
Destacada siguiente|Next featured|In evidenza successiva|Suivante à la une
Destacada ·|Featured ·|In evidenza ·|À la une ·
El repositorio no incluye una descripción corta.|The repository has no short description.|Il repository non include una descrizione breve.|Le dépôt ne fournit pas de courte description.
Todas|All|Tutte|Toutes
Nuevo desde tu última visita|New since your last visit|Novità dall'ultima visita|Nouveau depuis votre dernière visite
Más populares|Most popular|Più popolari|Les plus populaires
Compatibles sin root|Compatible without root|Compatibili senza root|Compatibles sans root
Instaladas|Installed|Installate|Installées
Orden|Sort|Ordina|Tri
Popularidad|Popularity|Popolarità|Popularité
Nombre|Name|Nome|Nom
Nada con estos filtros|Nothing matches these filters|Nulla con questi filtri|Rien avec ces filtres
Prueba con otra categoría o quita algún filtro.|Try another category or remove a filter.|Prova un'altra categoria o togli un filtro.|Essayez une autre catégorie ou retirez un filtre.
Quitar filtros|Clear filters|Togli i filtri|Effacer les filtres
Borrar|Clear|Cancella|Effacer
Resultados|Results|Risultati|Résultats
Ideas para empezar|Ideas to get started|Idee per iniziare|Pour commencer
Las más populares del catálogo|The most popular in the catalogue|Le più popolari del catalogo|Les plus populaires du catalogue
Sin resultados|No results|Nessun risultato|Aucun résultat
Ninguna app coincide con «|No app matches “|Nessuna app corrisponde a «|Aucune appli ne correspond à «
». Prueba con menos letras o con el nombre en inglés.|”. Try fewer letters or the English name.|». Prova con meno lettere o con il nome inglese.|». Essayez moins de lettres ou le nom anglais.
Aún no has instalado nada|You haven't installed anything yet|Non hai ancora installato nulla|Vous n'avez encore rien installé
Lo que instales desde Bazar TV aparecerá aquí, con sus actualizaciones.|What you install from Bazar TV will appear here, with its updates.|Ciò che installi da Bazar TV apparirà qui, con gli aggiornamenti.|Ce que vous installez depuis Bazar TV apparaîtra ici, avec ses mises à jour.
Explorar el catálogo|Browse the catalogue|Sfoglia il catalogo|Parcourir le catalogue
actualización pendiente|pending update|aggiornamento in attesa|mise à jour en attente
actualizaciones pendientes|pending updates|aggiornamenti in attesa|mises à jour en attente
Ver|View|Vedi|Voir
Instaladas por otra vía|Installed another way|Installate in altro modo|Installées autrement
· no están en el catálogo, así que no se actualizan solas|· not in the catalogue, so they don't update on their own|· non sono nel catalogo, quindi non si aggiornano da sole|· hors catalogue, elles ne se mettent pas à jour seules
Busca por nombre, descripción o repositorio|Search by name, description or repository|Cerca per nome, descrizione o repository|Cherchez par nom, description ou dépôt
Esta app no está en el catálogo: solo se puede abrir o desinstalar|Not in the catalogue: it can only be opened or uninstalled|Non è nel catalogo: si può solo aprire o disinstallare|Hors catalogue : on peut seulement l'ouvrir ou la désinstaller
hay una versión nueva|a new version is available|c'è una nuova versione|nouvelle version disponible
versión fijada|version pinned|versione bloccata|version figée
Abrir|Open|Apri|Ouvrir
Desinstalar|Uninstall|Disinstalla|Désinstaller
Oficial|Official|Ufficiale|Officiel
Autor|Author|Autore|Auteur
Comunidad|Community|Comunità|Communauté
Propio|Yours|Tuo|Personnel
No se pudieron consultar las novedades:|Could not check what's new:|Impossibile consultare le novità:|Impossible de consulter les nouveautés :
Buscando las novedades…|Looking for what's new…|Ricerca delle novità…|Recherche des nouveautés…
El autor no ha publicado las novedades de esta app.|The author has not published release notes.|L'autore non ha pubblicato le novità.|L'auteur n'a pas publié de nouveautés.
Nuevo|New|Nuovo|Nouveau
Sin detalles.|No details.|Nessun dettaglio.|Aucun détail.
Preparando…|Preparing…|Preparazione…|Préparation…
Actualizar todo|Update all|Aggiorna tutto|Tout mettre à jour
Comprobar ahora|Check now|Controlla ora|Vérifier
actualización disponible|update available|aggiornamento disponibile|mise à jour disponible
actualizaciones disponibles|updates available|aggiornamenti disponibili|mises à jour disponibles
Todo al día|All up to date|Tutto aggiornato|Tout est à jour
Comprobando…|Checking…|Controllo…|Vérification…
Última comprobación:|Last checked:|Ultimo controllo:|Dernière vérification :
app instalada|installed app|app installata|appli installée
apps instaladas|installed apps|app installate|applis installées
tamaño no indicado|size not given|dimensione non indicata|taille non indiquée
Sin huella: te pedirá confirmación|No checksum: it will ask you to confirm|Senza impronta: chiederà conferma|Sans empreinte : une confirmation sera demandée
Novedades|What's new|Novità|Nouveautés
Ocultar|Hide|Nascondi|Masquer
novedades de|what's new in|novità di|nouveautés de
Cancelar|Cancel|Annulla|Annuler
Ya se está instalando: ahora no se puede cancelar|Already installing: it can't be cancelled now|Installazione in corso: non si può più annullare|Installation en cours : impossible d'annuler
Tus apps, en su última versión|Your apps, on their latest version|Le tue app, all'ultima versione|Vos applis, à la dernière version
Cuando instales apps desde Bazar TV, sus versiones nuevas saldrán aquí.|When you install apps from Bazar TV, new versions will show here.|Quando installi app da Bazar TV, le nuove versioni appariranno qui.|Quand vous installez des applis depuis Bazar TV, les nouvelles versions apparaîtront ici.
Puede que su repositorio la haya retirado o que lo hayas apagado.|Its repository may have removed it, or you turned it off.|Il repository potrebbe averla rimossa, o l'hai disattivato.|Son dépôt l'a peut-être retirée, ou vous l'avez désactivé.
No se pudo completar|Could not finish|Impossibile completare|Impossible de terminer
No es compatible con la versión de webOS de tu tele.|Not compatible with your TV's webOS version.|Non compatibile con la versione webOS della tua TV.|Incompatible avec la version webOS de votre télé.
Versión|Version|Versione|Version
Tamaño|Size|Dimensione|Taille
No indicado|Not given|Non indicata|Non indiquée
Descargas|Downloads|Download|Téléchargements
Sin datos|No data|Nessun dato|Aucune donnée
Repositorio|Repository|Repository|Dépôt
Ampliar captura|Enlarge screenshot|Ingrandisci immagine|Agrandir la capture
Imagen no disponible|Image unavailable|Immagine non disponibile|Image indisponible
Descripción|Description|Descrizione|Description
No se pudieron cargar los detalles:|Could not load the details:|Impossibile caricare i dettagli:|Impossible de charger les détails :
Cargando detalles…|Loading details…|Caricamento dettagli…|Chargement des détails…
El repositorio no incluye una descripción.|The repository has no description.|Il repository non include una descrizione.|Le dépôt ne fournit pas de description.
¿Funciona en tu tele?|Will it work on your TV?|Funziona sulla tua TV?|Fonctionne sur votre télé ?
Compatible con tu tele|Compatible with your TV|Compatibile con la tua TV|Compatible avec votre télé
No es compatible|Not compatible|Non compatibile|Non compatible
Compatibilidad sin confirmar|Compatibility unconfirmed|Compatibilità non confermata|Compatibilité non confirmée
Pide webOS|Requires webOS|Richiede webOS|Demande webOS
y tienes la|and you have|e tu hai|et vous avez
El repositorio no lo indica|The repository doesn't say|Il repository non lo indica|Le dépôt ne l'indique pas
Archivo verificable|Verifiable file|File verificabile|Fichier vérifiable
Archivo sin huella|File without checksum|File senza impronta|Fichier sans empreinte
Se comprueba antes de instalar|Checked before installing|Verificato prima dell'installazione|Vérifié avant l'installation
No se puede comprobar que sea el original|Can't verify it is the original|Non si può verificare che sia l'originale|Impossible de vérifier que c'est l'original
Origen de la comunidad|Community source|Origine della comunità|Source communautaire
Recopilación de la comunidad, sin revisar|Community collection, not reviewed|Raccolta della comunità, non controllata|Compilation communautaire, non vérifiée
Solo para algunos procesadores|Only for some processors|Solo per alcuni processori|Seulement pour certains processeurs
Elige de dónde instalarla|Choose where to install it from|Scegli da dove installarla|Choisissez la source
Origen|Source|Origine|Source
recomendado|recommended|consigliata|recommandée
Código o web:|Code or website:|Codice o sito:|Code ou site :
Identificador:|Identifier:|Identificativo:|Identifiant :
El origen «|The source “|La fonte «|La source «
» no pide root: puedes elegirlo en la lista.|” needs no root: you can pick it in the list.|» non richiede il root: puoi sceglierla nell'elenco.|» ne demande pas le root : choisissez-la dans la liste.
Requiere root|Requires root|Richiede il root|Nécessite le root
Pide root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.|It needs root and your TV doesn't have it. You can install it, but it might not work.|Richiede il root e la tua TV non ce l'ha. Puoi installarla, ma potrebbe non funzionare.|Elle exige le root et votre télé n'en a pas. Vous pouvez l'installer, mais elle risque de ne pas fonctionner.
Usa el root de tu tele.|It uses your TV's root.|Usa il root della tua TV.|Elle utilise le root de votre télé.
¿Actualizar sin root?|Update without root?|Aggiornare senza root?|Mettre à jour sans root ?
Actualizar igualmente|Update anyway|Aggiorna comunque|Mettre à jour quand même
» no indica si necesita root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.|» doesn't say whether it needs root and your TV doesn't have it. You can install it, but it might not work.|» non indica se richiede il root e la tua TV non ce l'ha. Puoi installarla, ma potrebbe non funzionare.|» n'indique pas si elle exige le root et votre télé n'en a pas. Vous pouvez l'installer, mais elle pourrait ne pas fonctionner.
» empieza a pedir root en esta versión y tu tele no lo tiene. Puedes actualizarla, pero podría no funcionar.|» starts asking for root in this version and your TV doesn't have it. You can update it, but it might not work.|» in questa versione inizia a richiedere il root e la tua TV non ce l'ha. Puoi aggiornarla, ma potrebbe non funzionare.|» exige le root à partir de cette version et votre télé n'en a pas. Vous pouvez la mettre à jour, mais elle pourrait ne pas fonctionner.
Esta app no indica si necesita root y tu tele no lo tiene: podría no funcionar|This app doesn't say whether it needs root and your TV doesn't have it: it might not work|Questa app non indica se richiede il root e la tua TV non ce l'ha: potrebbe non funzionare|Cette appli n'indique pas si elle exige le root et votre télé n'en a pas : elle pourrait ne pas fonctionner
Esta versión empieza a pedir root y tu tele no lo tiene: podría no funcionar|This version starts asking for root and your TV doesn't have it: it might not work|Questa versione inizia a richiedere il root e la tua TV non ce l'ha: potrebbe non funzionare|Cette version exige le root et votre télé n'en a pas : elle pourrait ne pas fonctionner
¿Instalar sin root?|Install without root?|Installare senza root?|Installer sans root ?
» pide root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.|» needs root and your TV doesn't have it. You can install it, but it might not work.|» richiede il root e la tua TV non ce l'ha. Puoi installarla, ma potrebbe non funzionare.|» exige le root et votre télé n'en a pas. Vous pouvez l'installer, mais elle risque de ne pas fonctionner.
pide root: podría no funcionar|needs root: it might not work|richiede il root: potrebbe non funzionare|exige le root : elle risque de ne pas fonctionner
Esta app pide root y tu tele no lo tiene: podría no funcionar|This app needs root and your TV doesn't have it: it might not work|Questa app richiede il root e la tua TV non ce l'ha: potrebbe non funzionare|Cette appli exige le root et votre télé n'en a pas : elle risque de ne pas fonctionner
No necesita root|No root needed|Non richiede il root|Sans root
El repositorio no indica si necesita root. Puede que no funcione del todo.|The repository doesn't say if it needs root. It may not fully work.|Il repository non indica se serve il root. Potrebbe non funzionare del tutto.|Le dépôt n'indique pas si le root est requis. Elle peut mal fonctionner.
: empezará cuando acabe la anterior|: will start after the previous one|: inizierà dopo la precedente|: commencera après la précédente
La desinstalación no se puede cancelar|Uninstalling can't be cancelled|La disinstallazione non si può annullare|La désinstallation ne peut pas être annulée
Instalar la|Install|Installa la|Installer la
Actualizar a la|Update to|Aggiorna alla|Passer à la
Tienes la|You have|Hai la|Vous avez la
Hay una versión nueva|A new version is available|C'è una nuova versione|Une nouvelle version existe
Está al día|Up to date|È aggiornata|À jour
Hay una más nueva en otro origen|There’s a newer one from another source|Ce n’è una più nuova in un’altra fonte|Il y en a une plus récente dans une autre source
Instalar|Install|Installa|Installer
No se puede instalar|Can't be installed|Non installabile|Installation impossible
App de terceros|Third-party app|App di terze parti|Appli tierce
Sin huella: te pediremos confirmación|No checksum: we'll ask you to confirm|Senza impronta: chiederemo conferma|Sans empreinte : nous demanderons confirmation
Se instala con el modo desarrollador|Installed via developer mode|Si installa con la modalità sviluppatore|Installée via le mode développeur
La última vez falló:|Last time it failed:|L'ultima volta è fallita:|La dernière tentative a échoué :
Volver a la|Back to|Torna alla|Revenir à la
Versión fijada|Version pinned|Versione bloccata|Version figée
No actualizar|Don't update|Non aggiornare|Ne pas mettre à jour
Volverá a actualizarse|It will update again|Tornerà ad aggiornarsi|Elle sera de nouveau mise à jour
«Actualizar todo» la saltará|“Update all” will skip it|«Aggiorna tutto» la salterà|« Tout mettre à jour » l'ignorera
Oculta|Hidden|Nascosta|Masquée
Vuelve a salir en el catálogo|It shows in the catalogue again|Torna nel catalogo|Elle réapparaît au catalogue
Ya no saldrá en el catálogo. Se recupera en Ajustes|Hidden from the catalogue. Restore it in Settings|Non apparirà più nel catalogo. Si recupera in Impostazioni|Masquée du catalogue. À retrouver dans les Réglages
Categoría:|Category:|Categoria:|Catégorie :
¿Volver a la|Go back to|Tornare alla|Revenir à la
Se instalará encima de la|It will be installed over|Verrà installata sopra la|Elle remplacera la
desde «|from “|da «|depuis «
» y la versión quedará fijada. Algunas apps pueden perder sus ajustes al volver atrás.|” and the version will be pinned. Some apps may lose settings when going back.|» e la versione resterà bloccata. Alcune app possono perdere le impostazioni.|» et la version sera figée. Certaines applis peuvent perdre leurs réglages.
Volver a esa versión|Go back to that version|Torna a quella versione|Revenir à cette version
Categoría|Category|Categoria|Catégorie
Categoría de «|Category of “|Categoria di «|Catégorie de «
La automática|Automatic|Automatica|Automatique
de|of|di|de
Captura|Screenshot|Immagine|Capture
Repositorios|Repositories|Repository|Dépôts
La app|The app|L'app|L'appli
Tus apps|Your apps|Le tue app|Vos applis
Teléfono|Phone|Telefono|Téléphone
Tu tele|Your TV|La tua TV|Votre télé
Todos|All|Tutti|Tous
Propios|Yours|Tuoi|Personnels
Oficiales|Official|Ufficiali|Officiels
De autores|Authors|Degli autori|D'auteurs
Con errores|With errors|Con errori|En erreur
Añadir repositorio|Add repository|Aggiungi repository|Ajouter un dépôt
Ejemplo: https://ejemplo.org/apps.json|Example: https://example.org/apps.json|Esempio: https://esempio.org/apps.json|Exemple : https://exemple.org/apps.json
Añadir|Add|Aggiungi|Ajouter
Cargando repositorios…|Loading repositories…|Caricamento repository…|Chargement des dépôts…
Apagado|Off|Disattivato|Désactivé
Error:|Error:|Errore:|Erreur :
guardadas|saved|salvate|enregistrées
Sin leer aún|Not read yet|Non ancora letto|Pas encore lu
Quitar|Remove|Rimuovi|Retirer
Apagar|Turn off|Disattiva|Désactiver
Activar|Turn on|Attiva|Activer
Apariencia|Appearance|Aspetto|Apparence
Mando con puntero|Pointer remote|Telecomando puntatore|Télécommande pointeur
Desplazar en los bordes|Scroll at the edges|Scorri ai bordi|Défiler sur les bords
Con el puntero en un borde, la pantalla avanza sola|With the pointer at an edge, the screen scrolls by itself|Con il puntatore sul bordo, lo schermo scorre da solo|Pointeur au bord : l'écran défile tout seul
Actualizar catálogo|Update catalogue|Aggiorna catalogo|Actualiser le catalogue
Leyendo los repositorios…|Reading the repositories…|Lettura dei repository…|Lecture des dépôts…
, actualizado|, updated|, aggiornato|, mis à jour
Copia de tus apps|Backup of your apps|Copia delle tue app|Sauvegarde de vos applis
Se hará sola al instalar apps|It's made automatically when you install apps|Si crea da sola quando installi app|Elle se fait seule quand vous installez des applis
app guardada|saved app|app salvata|appli enregistrée
apps guardadas|saved apps|app salvate|applis enregistrées
sin instalar|not installed|non installate|non installées
Restaurar|Restore|Ripristina|Restaurer
Olvidar|Forget|Dimentica|Oublier
Olvidar las apps que faltan|Forget the missing apps|Dimentica le app mancanti|Oublier les applis manquantes
Si caduca el modo desarrollador, se borran las apps, pero la copia se queda.|If developer mode expires the apps are erased, but the backup stays.|Se la modalità sviluppatore scade le app vengono cancellate, ma la copia resta.|Si le mode développeur expire, les applis sont effacées mais la sauvegarde reste.
Versiones fijadas|Pinned versions|Versioni bloccate|Versions figées
Ninguna. Desde la ficha de una app instalada puedes pedir que no se actualice.|None. On an installed app's page you can stop it from updating.|Nessuna. Dalla scheda di un'app installata puoi bloccarne gli aggiornamenti.|Aucune. Depuis la fiche d'une appli installée, vous pouvez bloquer sa mise à jour.
Soltar|Unpin|Sblocca|Libérer
Apps ocultas|Hidden apps|App nascoste|Applis masquées
Ninguna. Desde la ficha de una app puedes quitarla del catálogo.|None. On an app's page you can hide it from the catalogue.|Nessuna. Dalla scheda di un'app puoi toglierla dal catalogo.|Aucune. Depuis la fiche d'une appli, vous pouvez la retirer du catalogue.
Mostrar|Show|Mostra|Afficher
Código QR para conectar el teléfono|QR code to connect your phone|Codice QR per collegare il telefono|Code QR pour connecter le téléphone
Consultando…|Checking…|Controllo…|Consultation…
Usar el teléfono|Use your phone|Usa il telefono|Utiliser le téléphone
Conexión con el móvil|Phone connection|Connessione col telefono|Connexion au mobile
Solo dentro de tu red de casa|Only inside your home network|Solo nella rete di casa|Uniquement sur votre réseau local
Dirección:|Address:|Indirizzo:|Adresse :
Es una conexión sin cifrar dentro de casa. Tras apagar la tele, abre Bazar TV una vez para que el móvil vuelva a encontrarla.|It's an unencrypted connection inside your home. After turning the TV off, open Bazar TV once so your phone can find it again.|È una connessione non cifrata in casa. Dopo aver spento la TV, apri Bazar TV una volta perché il telefono la ritrovi.|Connexion non chiffrée, chez vous uniquement. Après avoir éteint la télé, ouvrez Bazar TV une fois pour que le mobile la retrouve.
Teléfonos conectados|Connected phones|Telefoni collegati|Téléphones connectés
Usado|Used|Usato|Utilisé
Ninguno todavía|None yet|Ancora nessuno|Aucun pour l'instant
Conectar un teléfono|Connect a phone|Collega un telefono|Connecter un téléphone
Escanéalo con la cámara del móvil, o escribe en su navegador la dirección y este PIN:|Scan it with your phone's camera, or type the address in its browser and this PIN:|Inquadralo con la fotocamera, oppure scrivi l'indirizzo nel browser e questo PIN:|Scannez-le avec l'appareil photo, ou tapez l'adresse dans le navigateur puis ce code PIN :
Se mostrará un código que sirve una sola vez y caduca en 5 minutos.|A single-use code will be shown; it expires in 5 minutes.|Verrà mostrato un codice monouso che scade in 5 minuti.|Un code à usage unique s'affichera ; il expire dans 5 minutes.
Mostrar código|Show code|Mostra codice|Afficher le code
Caduca en|Expires in|Scade tra|Expire dans
No disponible|Not available|Non disponibile|Indisponible
Modelo|Model|Modello|Modèle
Espacio para apps|Space for apps|Spazio per le app|Espace pour les applis
libres|free|liberi|libres
La tele no da este dato|The TV doesn't provide this|La TV non fornisce questo dato|La télé ne donne pas cette information
Modo desarrollador|Developer mode|Modalità sviluppatore|Mode développeur
Quedan|Time left:|Restano|Il reste
La tele no da el tiempo restante|The TV doesn't report the time left|La TV non indica il tempo restante|La télé n'indique pas le temps restant
Mantenerlo activo|Keep it active|Mantienila attiva|Le garder actif
Renueva el contador al abrir Bazar TV y cada pocas horas|Renews the timer when Bazar TV opens and every few hours|Rinnova il contatore all'apertura di Bazar TV e ogni poche ore|Renouvelle le compteur à l'ouverture de Bazar TV et toutes les quelques heures
Renovar ahora|Renew now|Rinnova ora|Renouveler
Sesión renovada|Session renewed|Sessione rinnovata|Session renouvelée
Necesita internet. Si la tele pasa más tiempo apagada que el que queda, caducará igualmente.|Needs internet. If the TV stays off longer than the time left, it will still expire.|Serve internet. Se la TV resta spenta più del tempo residuo, scadrà comunque.|Internet requis. Si la télé reste éteinte plus longtemps que le temps restant, il expirera quand même.
¿Instalar sin comprobar el archivo?|Install without checking the file?|Installare senza verificare il file?|Installer sans vérifier le fichier ?
El repositorio de «|The repository of “|Il repository di «|Le dépôt de «
» no publica la huella del archivo, así que Bazar TV no puede comprobar que sea el original. Instálala solo si te fías de su autor.|” publishes no checksum, so Bazar TV can't verify the file. Install it only if you trust its author.|» non pubblica l'impronta, quindi Bazar TV non può verificare il file. Installala solo se ti fidi dell'autore.|» ne publie pas d'empreinte : Bazar TV ne peut pas vérifier le fichier. Installez-la seulement si vous faites confiance à l'auteur.
Instalar igualmente|Install anyway|Installa comunque|Installer quand même
¿Desinstalar «|Uninstall “|Disinstallare «|Désinstaller «
Se borrarán la app y sus datos de la tele.|The app and its data will be erased from the TV.|L'app e i suoi dati verranno cancellati dalla TV.|L'appli et ses données seront effacées de la télé.
Podrás volver a instalarla desde el catálogo.|You can reinstall it from the catalogue.|Potrai reinstallarla dal catalogo.|Vous pourrez la réinstaller depuis le catalogue.
No está en el catálogo, así que no podrás recuperarla desde aquí.|It isn't in the catalogue, so you can't recover it from here.|Non è nel catalogo, quindi non potrai recuperarla da qui.|Elle n'est pas au catalogue : impossible de la récupérer ici.
Ya no se puede cancelar|It can no longer be cancelled|Non si può più annullare|Impossible d'annuler maintenant
Ya están todas en cola|They are all queued already|Sono già tutte in coda|Elles sont déjà toutes en attente
actualización en cola|update queued|aggiornamento in coda|mise à jour en attente
actualizaciones en cola|updates queued|aggiornamenti in coda|mises à jour en attente
No se ha puesto nada en cola|Nothing was queued|Nulla messo in coda|Rien n'a été mis en attente
omitida|skipped|saltata|ignorée
omitidas|skipped|saltate|ignorées
porque piden confirmación:|because they need confirmation:|perché chiedono conferma:|car elles demandent confirmation :
actualízala con su botón|update it with its own button|aggiornala col suo pulsante|mettez-la à jour avec son bouton
actualízalas una a una|update them one by one|aggiornale una alla volta|mettez-les à jour une par une
no es compatible con esta tele|not compatible with this TV|non compatibile con questa TV|incompatible avec cette télé
sin huella: instálala desde su ficha|no checksum: install it from its page|senza impronta: installala dalla sua scheda|sans empreinte : installez-la depuis sa fiche
ya no está en ningún repositorio|no longer in any repository|non è più in nessun repository|n'est plus dans aucun dépôt
No se puede restaurar sola:|Can't be restored automatically:|Non si può ripristinare da sola:|Restauration automatique impossible :
No falta ninguna app|No app is missing|Non manca nessuna app|Aucune appli ne manque
¿Restaurar|Restore|Ripristinare|Restaurer
Se instalarán|These will be installed:|Verranno installate|Seront installées
Se quedan fuera:|Left out:|Restano fuori:|Laissées de côté :
app en cola|app queued|app in coda|appli en attente
apps en cola|apps queued|app in coda|applis en attente
¿Olvidar|Forget|Dimenticare|Oublier
Ignorar|Ignore|Ignora|Ignorer
Ignorar todas|Ignore all|Ignora tutte|Tout ignorer
¿Ignorar|Ignore|Ignorare|Ignorer
No se restaurarán y saldrán de la copia. Podrás instalarlas desde el catálogo si están en él.|They won’t be restored and will leave the backup. You can still install them from the catalogue if they’re in it.|Non saranno ripristinate e usciranno dalla copia. Potrai installarle dal catalogo, se ci sono.|Elles ne seront pas restaurées et quitteront la sauvegarde. Vous pourrez les installer depuis le catalogue si elles y sont.
Saldrán de la copia:|These leave the backup:|Usciranno dalla copia:|Retirées de la sauvegarde :
¿Quitar «|Remove “|Rimuovere «|Retirer «
Sus apps dejarán de salir en el catálogo. Las que ya tengas instaladas seguirán en la tele.|Its apps will leave the catalogue. Installed ones stay on the TV.|Le sue app usciranno dal catalogo. Quelle installate restano sulla TV.|Ses applis quitteront le catalogue. Celles installées restent sur la télé.
Quitar repositorio|Remove repository|Rimuovi repository|Retirer le dépôt
Repositorio quitado|Repository removed|Repository rimosso|Dépôt retiré
Escribe la dirección del repositorio|Type the repository address|Scrivi l'indirizzo del repository|Saisissez l'adresse du dépôt
La dirección tiene que empezar por https://|The address must start with https://|L'indirizzo deve iniziare con https://|L'adresse doit commencer par https://
Añadido:|Added:|Aggiunto:|Ajouté :
Escribe la dirección de un repositorio con el formato de Homebrew Channel, por ejemplo https://ejemplo.org/apps.json. Se comprobará antes de añadirlo.|Type the address of a repository in Homebrew Channel format, e.g. https://example.org/apps.json. It will be checked first.|Scrivi l'indirizzo di un repository in formato Homebrew Channel, es. https://esempio.org/apps.json. Verrà controllato prima.|Saisissez l'adresse d'un dépôt au format Homebrew Channel, p. ex. https://exemple.org/apps.json. Il sera vérifié avant.
se ha desinstalado|has been uninstalled|è stata disinstallata|a été désinstallée
está lista para usar|is ready to use|è pronta|est prête
está lista|is ready|è pronta|est prête
Instalación de|Installation of|Installazione di|Installation de
cancelada|cancelled|annullata|annulée
No se pudo desinstalar|Could not uninstall|Impossibile disinstallare|Impossible de désinstaller
No se pudo instalar|Could not install|Impossibile installare|Impossible d'installer
Tienes|You have|Hai|Vous avez
sin instalar. Restáuralas en Ajustes, en «Tus apps».|not installed. Restore them in Settings, under “Your apps”.|non installate. Ripristinale in Impostazioni, in «Le tue app».|non installées. Restaurez-les dans Réglages, « Vos applis ».
Catálogo actualizado:|Catalogue updated:|Catalogo aggiornato:|Catalogue mis à jour :
¿Instalar desde otro origen?|Install from another source?|Installare da un'altra fonte?|Installer depuis une autre source ?
Instalaste esta app desde|You installed this app from|Hai installato questa app da|Vous avez installé cette appli depuis
No sabemos de dónde se instaló esta app.|We don't know where this app was installed from.|Non sappiamo da dove sia stata installata questa app.|Nous ne savons pas d'où cette appli a été installée.
Esta versión viene de|This version comes from|Questa versione arriva da|Cette version vient de
otro repositorio|another repository|un altro repository|un autre dépôt
, que puede ser otra persona.|, which may be someone else.|, che potrebbe essere un'altra persona.|, qui peut être quelqu'un d'autre.
ahora viene de otro repositorio: instálala desde su ficha|now comes from another repository: install it from its page|ora arriva da un altro repository: installala dalla sua scheda|vient maintenant d'un autre dépôt : installez-la depuis sa fiche
mismo archivo|same file|stesso file|même fichier
Con root, una app puede controlar toda la tele.|With root, an app can control the whole TV.|Con il root, un'app può controllare tutta la TV.|Avec le root, une appli peut contrôler toute la télé.
Historial|History|Cronologia|Historique
Instalada|Installed|Installata|Installée
Desinstalada|Uninstalled|Disinstallata|Désinstallée
Aún no hay nada. Aquí verás lo que se instala o se quita, y desde qué móvil.|Nothing yet. You'll see what gets installed or removed here, and from which phone.|Ancora niente. Qui vedrai cosa si installa o si rimuove, e da quale telefono.|Rien pour l'instant. Vous verrez ici ce qui est installé ou retiré, et depuis quel téléphone.
Borrar historial|Clear history|Cancella cronologia|Effacer l'historique
¿Borrar el historial?|Clear the history?|Cancellare la cronologia?|Effacer l'historique ?
Se olvidará lo que se ha instalado o quitado hasta ahora. Las apps no se tocan.|What was installed or removed so far will be forgotten. The apps are not touched.|Si dimenticherà ciò che è stato installato o rimosso finora. Le app non vengono toccate.|Ce qui a été installé ou retiré sera oublié. Les applis ne sont pas touchées.
Esta versión viene de otro origen distinto al de tu app instalada|This version comes from a different source than your installed app|Questa versione arriva da una fonte diversa da quella dell'app installata|Cette version vient d'une autre source que votre appli installée
Esta versión de Bazar TV no trae una firma válida: no se instala|This Bazar TV version has no valid signature: it won't be installed|Questa versione di Bazar TV non ha una firma valida: non verrà installata|Cette version de Bazar TV n'a pas de signature valide : elle ne sera pas installée
Ya hay 10 teléfonos conectados. Quita uno en Ajustes → Teléfono y vuelve a intentarlo.|There are already 10 phones connected. Remove one in Settings → Phone and try again.|Ci sono già 10 telefoni collegati. Rimuovine uno in Impostazioni → Telefono e riprova.|10 téléphones sont déjà connectés. Retirez-en un dans Réglages → Téléphone et réessayez.
El repositorio es demasiado grande (más de 8 MB)|The repository is too large (over 8 MB)|Il repository è troppo grande (oltre 8 MB)|Le dépôt est trop volumineux (plus de 8 Mo)
sin novedades|no news|nessuna novità|rien de nouveau
app nueva|new app|nuova app|nouvelle appli
apps nuevas|new apps|nuove app|nouvelles applis
Ya se está actualizando|Already updating|Aggiornamento già in corso|Mise à jour déjà en cours
No se pudo leer ningún repositorio: se conserva el catálogo anterior|No repository could be read: the previous catalogue is kept|Nessun repository leggibile: resta il catalogo precedente|Aucun dépôt lisible : l'ancien catalogue est conservé
No se pudo leer ningún repositorio|No repository could be read|Impossibile leggere i repository|Aucun dépôt lisible
Herramientas|Tools|Strumenti|Outils
Multimedia|Media|Multimedia|Multimédia
Streaming|Streaming|Streaming|Streaming
Juegos|Games|Giochi|Jeux
Servidor en casa|Home server|Server di casa|Serveur maison
Lanzadores|Launchers|Launcher|Lanceurs
Personalización|Customisation|Personalizzazione|Personnalisation
Sistema|System|Sistema|Système
Otras|Other|Altre|Autres
nunca|never|mai|jamais
hace {x}|{x} ago|{x} fa|il y a {x}
hace un momento|just now|poco fa|à l'instant
día|day|giorno|jour
días|days|giorni|jours
El servicio no contesta|The service is not answering|Il servizio non risponde|Le service ne répond pas
Respuesta ilegible del servicio|Unreadable reply from the service|Risposta illeggibile del servizio|Réponse illisible du service
El servicio no arrancó|The service did not start|Il servizio non è partito|Le service n'a pas démarré
El servicio tardó demasiado en contestar|The service took too long to answer|Il servizio ha impiegato troppo|Le service a mis trop de temps
No hay conexión con el servicio de la tienda|No connection to the store service|Nessuna connessione al servizio del negozio|Pas de connexion au service de la boutique
No se llega a la tele. ¿Está encendida, con Bazar TV abierta alguna vez?|Can't reach the TV. Is it on, with Bazar TV opened at least once?|TV non raggiungibile. È accesa, con Bazar TV aperta almeno una volta?|Télé injoignable. Est-elle allumée, Bazar TV ouverte au moins une fois ?
Este teléfono no está conectado|This phone is not connected|Questo telefono non è collegato|Ce téléphone n'est pas connecté
PIN de 6 cifras|6-digit PIN|PIN di 6 cifre|Code PIN à 6 chiffres
El PIN tiene 6 cifras|The PIN has 6 digits|Il PIN ha 6 cifre|Le code PIN a 6 chiffres
Conectar con la tele|Connect to the TV|Collegati alla TV|Se connecter à la télé
En la tele: Ajustes → Teléfono → Mostrar código. Escanea el QR o escribe aquí el PIN.|On the TV: Settings → Phone → Show code. Scan the QR or type the PIN here.|Sulla TV: Impostazioni → Telefono → Mostra codice. Inquadra il QR o scrivi qui il PIN.|Sur la télé : Réglages → Téléphone → Afficher le code. Scannez le QR ou tapez le PIN ici.
Conectar|Connect|Collega|Connecter
» no publica la huella, así que no se puede comprobar que sea el original. Instálala solo si te fías de su autor.|” publishes no checksum, so the file can't be verified. Install it only if you trust its author.|» non pubblica l'impronta, quindi il file non si può verificare. Installala solo se ti fidi.|» ne publie pas d'empreinte : fichier invérifiable. Installez-la seulement si vous faites confiance.
En cola en la tele|Queued on the TV|In coda sulla TV|En attente sur la télé
Nueva|New|Nuova|Nouvelle
Abriendo en la tele|Opening on the TV|Apertura sulla TV|Ouverture sur la télé
Sin conexión|Offline|Non connesso|Hors ligne
Actualizando…|Updating…|Aggiornamento…|Mise à jour…
Buscar apps|Search apps|Cerca app|Rechercher des applis
Conectando con la tele…|Connecting to the TV…|Connessione alla TV…|Connexion à la télé…
Nuevas|New|Nuove|Nouvelles
Ver más|Show more|Mostra altre|Voir plus
actualización|update|aggiornamento|mise à jour
actualizaciones|updates|aggiornamenti|mises à jour
piden confirmación: actualízalas una a una|need confirmation: update them one by one|chiedono conferma: aggiornale una alla volta|demandent confirmation : une par une
app de tu copia no está instalada|app from your backup is not installed|app della copia non installata|appli sauvegardée non installée
apps de tu copia no están instaladas|apps from your backup are not installed|app della copia non installate|applis sauvegardées non installées
en cola|queued|in coda|en attente
se quedan fuera|left out|restano fuori|laissées de côté
· fijada|· pinned|· bloccata|· figée
· fuera del catálogo|· not in the catalogue|· fuori catalogo|· hors catalogue
Dirección del repositorio|Repository address|Indirizzo del repository|Adresse du dépôt
Sus apps dejarán de salir en el catálogo.|Its apps will leave the catalogue.|Le sue app usciranno dal catalogo.|Ses applis quitteront le catalogue.
Sí|On|Sì|Oui
No|Off|No|Non
← Volver|← Back|← Indietro|← Retour
No es compatible con tu tele.|Not compatible with your TV.|Non compatibile con la tua TV.|Incompatible avec votre télé.
Categoría guardada|Category saved|Categoria salvata|Catégorie enregistrée
Sin huella: se te pedirá confirmación.|No checksum: you'll be asked to confirm.|Senza impronta: ti sarà chiesta conferma.|Sans empreinte : confirmation demandée.
Abrir en la tele|Open on the TV|Apri sulla TV|Ouvrir sur la télé
Quedará fijada. Algunas apps pueden perder sus ajustes al volver atrás.|It will be pinned. Some apps may lose settings when going back.|Resterà bloccata. Alcune app possono perdere le impostazioni.|Elle sera figée. Certaines applis peuvent perdre leurs réglages.
Volver a actualizar|Allow updates|Riattiva aggiornamenti|Réactiver les mises à jour
Mostrar en el catálogo|Show in the catalogue|Mostra nel catalogo|Afficher au catalogue
De dónde instalarla|Where to install it from|Da dove installarla|Source d'installation
Repositorio:|Repository:|Repository:|Dépôt :
Ver novedades|See what's new|Vedi novità|Voir les nouveautés
Idioma|Language|Lingua|Langue
Automático|Automatic|Automatico|Automatique
Ya hay una tarea en marcha para esta app|There is already a task running for this app|C'è già un'operazione in corso per questa app|Une tâche est déjà en cours pour cette appli
El archivo no coincide con la huella del repositorio. No se ha instalado.|The file doesn't match the repository checksum. Not installed.|Il file non corrisponde all'impronta del repository. Non installata.|Le fichier ne correspond pas à l'empreinte du dépôt. Non installée.
El archivo descargado no es un IPK válido|The downloaded file is not a valid IPK|Il file scaricato non è un IPK valido|Le fichier téléchargé n'est pas un IPK valide
La descarga tardó demasiado|The download took too long|Il download ha impiegato troppo|Le téléchargement a été trop long
La descarga se cortó|The download was interrupted|Il download si è interrotto|Le téléchargement a été interrompu
No queda espacio suficiente en la tele|Not enough space on the TV|Spazio insufficiente sulla TV|Espace insuffisant sur la télé
No queda espacio temporal en la tele|No temporary space left on the TV|Spazio temporaneo esaurito sulla TV|Plus d'espace temporaire sur la télé
No se pudo conectar|Could not connect|Impossibile connettersi|Connexion impossible
El archivo es demasiado grande|The file is too large|Il file è troppo grande|Le fichier est trop volumineux
Ese repositorio ya está|That repository is already there|Quel repository c'è già|Ce dépôt est déjà là
Aún se están leyendo los repositorios. Prueba en unos segundos|Repositories are still loading. Try again in a few seconds|I repository sono ancora in lettura. Riprova tra poco|Les dépôts sont en cours de lecture. Réessayez dans quelques secondes
El código ha caducado. Vuelve a «Conectar un teléfono» en la tele.|The code has expired. Generate another one on the TV.|Il codice è scaduto. Generane un altro sulla TV.|Le code a expiré. Générez-en un autre sur la télé.
Demasiados intentos. Genera otro código en la tele.|Too many attempts. Generate a new code on the TV.|Troppi tentativi. Genera un nuovo codice sulla TV.|Trop d'essais. Générez un nouveau code sur la télé.
No cabe en la tele: instalada ocupa {x} y quedan {y}.|Won't fit on the TV: installed it takes {x} and {y} are free.|Non ci sta sulla TV: installata occupa {x} e restano {y}.|Ne tient pas sur la télé : installée elle occupe {x} et il reste {y}.
No cabe en la tele: la descarga pesa {x} y quedan {y}.|Won't fit on the TV: the download is {x} and {y} are free.|Non ci sta sulla TV: il download pesa {x} e restano {y}.|Ne tient pas sur la télé : le téléchargement pèse {x} et il reste {y}.
(y {x} más)|(and {x} more)|(e altre {x})|(et {x} de plus)
no compatible|not compatible|non compatibile|non compatible
El servicio respondió con un error|The service returned an error|Il servizio ha risposto con un errore|Le service a renvoyé une erreur
Quedan libres en la tele:|Free on the TV:|Liberi sulla TV:|Libre sur la télé :
Ordenar por nombre|Sort by name|Ordina per nome|Trier par nom
Ordenar por tamaño|Sort by size|Ordina per dimensione|Trier par taille
No hay espacio en la tele para instalarla. Libera sitio desde «Mis apps».|Not enough space on the TV to install it. Free some up from “My apps”.|Spazio insufficiente sulla TV. Libera spazio da «Le mie app».|Pas assez de place sur la télé. Libérez-en depuis « Mes applis ».
Cargando…|Loading…|Caricamento…|Chargement…
fijada|pinned|bloccata|figée
fuera del catálogo|not in the catalogue|fuori catalogo|hors catalogue
¿Instalar este archivo?|Install this file?|Installare questo file?|Installer ce fichier ?
Solo instala archivos en los que confíes: la tele no puede comprobar de quién son.|Only install files you trust: the TV can't check who they're from.|Installa solo file di cui ti fidi: la TV non può verificarne l'origine.|N'installez que des fichiers de confiance : la télé ne peut pas vérifier leur origine.
Hay varios archivos. Elige uno:|There are several files. Pick one:|Ci sono più file. Scegline uno:|Plusieurs fichiers. Choisissez-en un :
Enviando a la tele…|Sending to the TV…|Invio alla TV…|Envoi vers la télé…
No se ha podido enviar el archivo|The file could not be sent|Impossibile inviare il file|Impossible d'envoyer le fichier
Dirección del IPK|IPK address|Indirizzo dell'IPK|Adresse de l'IPK
Archivo IPK|IPK file|File IPK|Fichier IPK
Elige primero un archivo|Choose a file first|Scegli prima un file|Choisissez d'abord un fichier
Desde un enlace|From a link|Da un link|Depuis un lien
El archivo .ipk, o la página del proyecto en GitHub.|The .ipk file, or the project's GitHub page.|Il file .ipk, o la pagina GitHub del progetto.|Le fichier .ipk, ou la page GitHub du projet.
Desde un archivo del teléfono|From a file on your phone|Da un file del telefono|Depuis un fichier du téléphone
Se envía a la tele y se instala. No cierres esta página mientras se envía.|It is sent to the TV and installed. Keep this page open while it uploads.|Viene inviato alla TV e installato. Non chiudere la pagina durante l'invio.|Il est envoyé à la télé puis installé. Gardez la page ouverte pendant l'envoi.
Enviar e instalar|Send and install|Invia e installa|Envoyer et installer
Ahí no hay ningún archivo .ipk|There is no .ipk file there|Lì non c'è nessun file .ipk|Aucun fichier .ipk à cet endroit
Ya se está enviando otro archivo|Another file is already being sent|È già in corso l'invio di un altro file|Un autre fichier est déjà en cours d'envoi
El archivo está vacío|The file is empty|Il file è vuoto|Le fichier est vide
No queda espacio temporal en la tele para recibirlo|Not enough temporary space on the TV to receive it|Spazio temporaneo insufficiente sulla TV per riceverlo|Pas assez d'espace temporaire sur la télé
El archivo no ha llegado entero|The file did not arrive complete|Il file non è arrivato intero|Le fichier n'est pas arrivé en entier
El archivo no es un IPK válido|The file is not a valid IPK|Il file non è un IPK valido|Le fichier n'est pas un IPK valide
descarga|download|download|téléchargement
descargas|downloads|download|téléchargements
Bazar TV solo se actualiza desde su repositorio|Bazar TV only updates from its own repository|Bazar TV si aggiorna solo dal proprio repository|Bazar TV ne se met à jour que depuis son propre dépôt
Ya tienes esta versión de Bazar TV|You already have this version of Bazar TV|Hai già questa versione di Bazar TV|Vous avez déjà cette version de Bazar TV
Bazar TV se está actualizando: espera a que termine|Bazar TV is updating: wait until it finishes|Bazar TV si sta aggiornando: attendi che finisca|Bazar TV se met à jour : attendez la fin
Al actualizarse se cierra la tienda: vuelve a abrirla después|The store closes while updating: open it again afterwards|Lo store si chiude durante l’aggiornamento: riaprilo dopo|La boutique se ferme pendant la mise à jour : rouvrez-la ensuite
Tienes la {x} y ya está la {y}. Al actualizarse, la tienda se cierra: vuelve a abrirla después. Los cambios están en Actualizaciones.|You have {x} and {y} is out. The store closes while updating: open it again afterwards. The changes are listed under Updates.|Hai la {x} ed è disponibile la {y}. Durante l’aggiornamento lo store si chiude: riaprilo dopo. Le novità sono in Aggiornamenti.|Vous avez la {x} et la {y} est disponible. La boutique se ferme pendant la mise à jour : rouvrez-la ensuite. Les nouveautés sont dans Mises à jour.
Hay una versión nueva de Bazar TV|A new version of Bazar TV is available|È disponibile una nuova versione di Bazar TV|Une nouvelle version de Bazar TV est disponible
Más tarde|Later|Più tardi|Plus tard
Descargada {x} veces|Downloaded {x} times|Scaricata {x} volte|Téléchargée {x} fois
Descargada 1 vez|Downloaded once|Scaricata 1 volta|Téléchargée 1 fois
Tamaño del texto|Text size|Dimensione del testo|Taille du texte
Normal|Normal|Normale|Normale
Grande|Large|Grande|Grand
Muy grande|Very large|Molto grande|Très grand
Buscar repositorios|Search repositories|Cerca repository|Rechercher des dépôts
Comprobando los repositorios…|Checking the repositories…|Controllo dei repository…|Vérification des dépôts…
Apagados|Off|Disattivati|Désactivés
Ningún repositorio coincide.|No repository matches.|Nessun repository corrisponde.|Aucun dépôt ne correspond.
La propia tienda no se puede fijar ni ocultar|The store itself cannot be pinned or hidden|Lo store stesso non può essere bloccato né nascosto|La boutique elle-même ne peut être ni figée ni masquée
https://ejemplo.org/apps.json|https://example.org/apps.json|https://esempio.org/apps.json|https://exemple.org/apps.json
https://github.com/usuario/proyecto|https://github.com/user/project|https://github.com/utente/progetto|https://github.com/utilisateur/projet
Acción desconocida|Unknown action|Azione sconosciuta|Action inconnue
Activa primero la conexión con el móvil|Turn on the phone connection first|Attiva prima la connessione col telefono|Activez d'abord la connexion au téléphone
App no encontrada|App not found|App non trovata|Appli introuvable
Bazar TV no puede instalarse a sí misma|Bazar TV can't install itself|Bazar TV non può installarsi da sola|Bazar TV ne peut pas s'installer elle-même
Bazar TV no puede quitarse a sí misma|Bazar TV can't remove itself|Bazar TV non può rimuoversi da sola|Bazar TV ne peut pas se supprimer elle-même
Categoría desconocida|Unknown category|Categoria sconosciuta|Catégorie inconnue
Demasiadas apps marcadas|Too many marked apps|Troppe app contrassegnate|Trop d'applis marquées
Demasiadas redirecciones|Too many redirects|Troppi reindirizzamenti|Trop de redirections
Demasiados repositorios|Too many repositories|Troppi repository|Trop de dépôts
Esa app no está instalada|That app is not installed|Quell'app non è installata|Cette appli n'est pas installée
Esa versión ya no está en el catálogo|That version is no longer in the catalogue|Quella versione non è più nel catalogo|Cette version n'est plus au catalogue
Falta confirmar: esta app no trae huella de verificación|Confirmation needed: this app has no checksum|Serve conferma: questa app non ha impronta di verifica|Confirmation requise : cette appli n'a pas d'empreinte
La tele cortó la operación|The TV stopped the operation|La TV ha interrotto l'operazione|La télé a interrompu l'opération
La tele no confirmó el final a tiempo|The TV didn't confirm completion in time|La TV non ha confermato in tempo|La télé n'a pas confirmé à temps
La tele no contesta|The TV doesn't answer|La TV non risponde|La télé ne répond pas
La tele no responde|The TV is not responding|La TV non risponde|La télé ne répond pas
Esta tele no permite instalar apps desde Bazar TV|This TV does not allow installing apps from Bazar TV|Questa TV non consente di installare app da Bazar TV|Cette télé ne permet pas d'installer des apps depuis Bazar TV
ninguna app se pudo leer|no app could be read|nessuna app leggibile|aucune appli lisible
No disponible en esta tele|Not available on this TV|Non disponibile su questa TV|Indisponible sur cette télé
No es compatible con tu versión de webOS|Not compatible with your webOS version|Non compatibile con la tua versione di webOS|Incompatible avec votre version de webOS
No queda espacio temporal en la tele para descargarla|Not enough temporary space on the TV to download it|Spazio temporaneo insufficiente sulla TV per scaricarla|Pas assez d'espace temporaire sur la télé
No se conserva ninguna versión anterior de esta app|No previous version of this app is kept|Nessuna versione precedente di questa app|Aucune version précédente de cette appli
No se pudo hablar con la tele|Could not talk to the TV|Impossibile comunicare con la TV|Impossible de communiquer avec la télé
No se pudo renovar (comprueba la conexión a internet)|Could not renew (check your internet connection)|Rinnovo non riuscito (controlla la connessione)|Renouvellement impossible (vérifiez la connexion)
no tiene formato de repositorio|not in repository format|non è in formato repository|pas au format dépôt
Petición demasiado grande|Request too large|Richiesta troppo grande|Requête trop grande
Petición ilegible|Unreadable request|Richiesta illeggibile|Requête illisible
Esta dirección no está permitida (red privada)|This address is not allowed (private network)|Questo indirizzo non è consentito (rete privata)|Cette adresse n'est pas autorisée (réseau privé)
Redirección a una conexión no segura|Redirected to an insecure connection|Reindirizzamento a una connessione non sicura|Redirection vers une connexion non sécurisée
Repositorio desconocido|Unknown repository|Repository sconosciuto|Dépôt inconnu
respuesta demasiado grande|response too large|risposta troppo grande|réponse trop grande
Respuesta ilegible de la tele|Unreadable reply from the TV|Risposta illeggibile dalla TV|Réponse illisible de la télé
No se pudo leer|Could not read|Impossibile leggere|Lecture impossible
Tardó demasiado en responder|It took too long to answer|Tempo di risposta scaduto|Délai de réponse dépassé
No es un JSON válido|Not valid JSON|JSON non valido|JSON invalide
La conexión se cortó|The connection dropped|La connessione si è interrotta|La connexion a été coupée
desconocido|unknown|sconosciuto|inconnu
La tele no está en una red de casa|The TV is not on a home network|La TV non è in una rete domestica|La télé n'est pas sur un réseau domestique
Sesión no válida|Invalid session|Sessione non valida|Session invalide
No existe|Not found|Non esiste|Introuvable
La tele rechazó la orden|The TV rejected the command|La TV ha rifiutato il comando|La télé a refusé la commande
Orden rechazada|Command rejected|Comando rifiutato|Commande refusée
Se seguirá intentando sola cada pocos segundos.|It will keep retrying by itself every few seconds.|Riproverà da solo ogni pochi secondi.|Nouvelle tentative automatique toutes les quelques secondes.
Solo se pueden quitar los repositorios que has añadido tú|You can only remove repositories you added|Puoi rimuovere solo i repository aggiunti da te|Seuls les dépôts ajoutés par vous peuvent être retirés
Es un fork de |It is a fork of |È un fork di |C'est un fork de 
Ver la original|View the original|Vedi l'originale|Voir l'originale
Forks|Forks|Fork|Forks
Mostrar más versiones|Show more versions|Mostra altre versioni|Afficher plus de versions
Mostrar menos versiones|Show fewer versions|Mostra meno versioni|Afficher moins de versions
Fork|Fork|Fork|Fork
Sin mantenimiento|Unmaintained|Senza manutenzione|Non maintenue
Archivada por su autor. Puede que no funcione.|Archived by its author. It may not work.|Archiviata dall'autore. Potrebbe non funzionare.|Archivée par son auteur. Elle peut ne pas fonctionner.
Instalar de todos modos|Install anyway|Installa comunque|Installer quand même
Se instala desde |Installs from |Si installa da |S'installe depuis 
Este repositorio está en: |This repository is at: |Questo repository è su: |Ce dépôt est sur :
iPhone, iPad y Android|iPhone, iPad and Android|iPhone, iPad e Android|iPhone, iPad et Android
Sin instalar nada: iPhone, iPad y cualquier navegador|Nothing to install: iPhone, iPad and any browser|Senza installare nulla: iPhone, iPad e qualsiasi browser|Sans rien installer : iPhone, iPad et tout navigateur
En Android, además, hay una app.|On Android there is also an app.|Su Android c'è anche un'app.|Sur Android, il y a aussi une appli.
Para tenerla como una app: toca Compartir y luego «Añadir a pantalla de inicio». Al abrirla desde el icono tendrás que conectar otra vez con un PIN nuevo.|To keep it like an app: tap Share, then “Add to Home Screen”. When you open it from the icon you will need to connect again with a new PIN.|Per averla come app: tocca Condividi e poi «Aggiungi a schermata Home». Aprendola dall'icona dovrai collegarti di nuovo con un PIN nuovo.|Pour l'avoir comme une appli : touchez Partager puis « Sur l'écran d'accueil ». En l'ouvrant depuis l'icône, il faudra vous reconnecter avec un nouveau PIN.
Entendido|Got it|Ok|Compris
Desde el icono de inicio no se puede escanear el QR: usa el PIN.|You can't scan the QR code from the home-screen icon: use the PIN.|Dall'icona Home non si può inquadrare il QR: usa il PIN.|Depuis l'icône d'accueil, impossible de scanner le QR : utilisez le PIN.
Espacio de la tele|TV storage|Spazio della TV|Espace de la télé
`.split('\n')) {
  const f = l.split('|'); if (f.length === 4) TEXTOS.set(f[0], f[{ en: 1, it: 2, fr: 3 }[IDIOMA]]);
}
const PATRONES = [
  [/^Sin cambios desde (\d+)\. Puede que no funcione\.$/, 'No changes since $1. It may not work.', 'Nessuna modifica dal $1. Potrebbe non funzionare.', 'Aucun changement depuis $1. Elle peut ne pas fonctionner.'],
  [/^Catálogo guardado el (.+)\. Puede no estar al día\.$/, 'Catalogue saved on $1. It may be out of date.', 'Catalogo salvato il $1. Potrebbe non essere aggiornato.', 'Catalogue enregistré le $1. Il peut ne plus être à jour.'],
  [/^Forks \((\d+)\)$/, 'Forks ($1)', 'Fork ($1)', 'Forks ($1)'],
  [/^Versión preliminar\./, 'Pre-release.', 'Versione preliminare.', 'Version préliminaire.'],
  [/^No hay espacio en la tele: instalada ocupa (.+) y quedan (.+)\. No se ha instalado\.$/, 'Not enough space on the TV: installed it takes $1 and $2 are free. Not installed.', 'Spazio insufficiente sulla TV: installata occupa $1 e restano $2. Non installata.', 'Espace insuffisant sur la télé : installée elle occupe $1 et il reste $2. Non installée.'],
  [/^No hay espacio en la tele: instalada ocupa (.+) y quedan (.+)\. No se ha descargado\.$/, 'Not enough space on the TV: installed it takes $1 and $2 are free. Not downloaded.', 'Spazio insufficiente sulla TV: installata occupa $1 e restano $2. Non scaricata.', 'Espace insuffisant sur la télé : installée elle occupe $1 et il reste $2. Non téléchargée.'],
  [/^No hay espacio en la tele: la descarga ya pesa (.+) y quedan (.+)\. No se ha descargado\.$/, 'Not enough space on the TV: the download alone is $1 and $2 are free. Not downloaded.', 'Spazio insufficiente sulla TV: il solo download pesa $1 e restano $2. Non scaricata.', 'Espace insuffisant sur la télé : le téléchargement pèse $1 et il reste $2. Non téléchargée.'],
  [/^El repositorio anuncia (.+) y ha llegado (.+): su ficha está mal\. No se ha instalado\.$/, 'The repository announces $1 but $2 arrived: its listing is wrong. Not installed.', 'Il repository indica $1 ma sono arrivati $2: la scheda è errata. Non installata.', 'Le dépôt annonce $1 mais $2 sont arrivés : sa fiche est fausse. Non installée.'],
  [/^El paquete dice ser «(.*)» y no la app elegida\. No se ha instalado\.$/, 'The package says it is “$1”, not the chosen app. Not installed.', 'Il pacchetto dice di essere «$1», non l\'app scelta. Non installata.', 'Le paquet dit être «$1» et non l\'appli choisie. Non installée.'],
  [/^Código incorrecto\. Intentos restantes: (\d+)\.$/, 'Wrong code. Attempts left: $1.', 'Codice errato. Tentativi rimasti: $1.', 'Code incorrect. Tentatives restantes : $1.'],
  [/^El archivo está mal formado: se han recuperado (\d+) entradas$/, 'The file is malformed: $1 entries were recovered', 'Il file è malformato: recuperate $1 voci', 'Le fichier est mal formé : $1 entrées récupérées'],
];
function tr(s) {
  if (IDIOMA === 'es' || typeof s !== 'string') return s;
  for (const [re, ...v] of PATRONES) if (re.test(s)) return s.replace(re, v[{ en: 0, it: 1, fr: 2 }[IDIOMA]]);
  const pre = /^No se pudo leer: ([\s\S]+)$/.exec(s); if (pre) return tr('No se pudo leer') + ': ' + tr(pre[1]);
  const m = /^(\s*)([\s\S]*?)(\s*)$/.exec(s), t = TEXTOS.get(m[2]);
  return t === undefined ? s : m[1] + t + m[3];
}
