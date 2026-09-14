package com.cadria.app.ui.features

data class FeatureHelp(
    val id: String,
    val category: String,
    val title: String,
    val description: String,
    val examples: List<String>,
    val note: String? = null,
    val available: Boolean = true,
    val requiresBackend: Boolean = false,
    val requiresInternet: Boolean = false,
    val androidPermission: String? = null,
)

object FeatureHelpCatalog {
    val features = listOf(
        FeatureHelp("whatsapp", "COMUNICACIÓN", "WhatsApp", "Envía mensajes nuevos y responde conversaciones recientes.", listOf("Dile a mamá que ya voy", "Escríbele a Carlos que llegué", "Mándale un WhatsApp a mi amor diciendo que voy en camino", "Respóndele a mamá que ya voy", "Qué me escribió mamá"), "Los mensajes nuevos abren WhatsApp para confirmar; responder requiere una notificación compatible.", androidPermission = "Acceso a notificaciones"),
        FeatureHelp("calls", "COMUNICACIÓN", "Llamadas", "Llama a contactos o números de teléfono de forma segura.", listOf("Llama a mamá", "Llámale a José", "Llama a Carlos al trabajo", "Marca +502 5555 1234", "Quiero hablar con Daniel"), "Si hay varios contactos posibles, CadrIA te pedirá aclararlo.", androidPermission = "Contactos y teléfono"),
        FeatureHelp("youtube_music", "MÚSICA", "YouTube Music", "Busca y reproduce música en YouTube Music.", listOf("Pon Birds of a Feather", "Reproduce The Climb", "Pon música de Billie Eilish", "Busca Birds of a Feather en YouTube Music", "Pon mi playlist para dormir"), "Algunas búsquedas pueden abrir resultados para que elijas.", requiresBackend = true, requiresInternet = true),
        FeatureHelp("media_controls", "MÚSICA", "Controles multimedia", "Controla la reproducción que ya está activa en el teléfono.", listOf("Pausa la música", "Reanuda la música", "Siguiente canción", "Canción anterior", "Sigue con la música")),
        FeatureHelp("reminders", "PRODUCTIVIDAD", "Recordatorios", "Crea y administra avisos locales que sobreviven al cierre.", listOf("Recuérdame en 10 minutos sacar la ropa", "Recuérdame mañana a las 8 entregar el trabajo", "Recuérdame el viernes pagar la tarjeta", "Qué recordatorios tengo", "Cancela el recordatorio de comprar pan")),
        FeatureHelp("scheduled_actions", "PRODUCTIVIDAD", "Acciones programadas", "Programa controles multimedia y de volumen para ejecutarlos más tarde.", listOf("Pon música en 10 minutos", "Pausa la música en media hora", "Pon el volumen al 30% en 15 minutos", "Qué acciones tengo programadas", "Cancela lo de la música"), "Las búsquedas de canciones pueden requerir tocar una notificación por restricciones de Android."),
        FeatureHelp("smart_replies", "COMUNICACIÓN", "Respuestas recomendadas", "Sugiere hasta tres respuestas breves para un mensaje reciente disponible.", listOf("Qué le puedo responder", "Dame respuestas para mamá", "Dame tres respuestas", "La segunda", "Envía esa"), "Solo se envía al backend el mensaje reciente seleccionado; el envío conserva la confirmación de WhatsApp.", requiresBackend = true, requiresInternet = true, androidPermission = "Acceso a notificaciones"),
        FeatureHelp("routines", "PRODUCTIVIDAD", "Rutinas personales", "Resume localmente tu día y tus recordatorios pendientes.", listOf("Buenos días, CadrIA", "Qué tengo hoy", "Dame mi resumen del día", "Qué tengo mañana", "Buenas noches, CadrIA"), "La primera versión es informativa y no modifica el teléfono."),
        FeatureHelp("alarms", "PRODUCTIVIDAD", "Alarmas", "Programa alarmas con una hora concreta.", listOf("Pon una alarma a las 7", "Pon una alarma a las 7:30", "Alarma mañana a las 6", "Despiértame mañana a las 8", "Alarma a las 6:15 pm")),
        FeatureHelp("timers", "PRODUCTIVIDAD", "Temporizadores", "Inicia cuentas regresivas con la duración que necesites.", listOf("Temporizador de 20 minutos", "Pon 30 segundos", "Temporizador de una hora", "Cuenta 5 minutos", "Temporizador de 1 hora y 20 minutos")),
        FeatureHelp("calendar", "PRODUCTIVIDAD", "Google Calendar", "Consulta, crea, mueve, renombra y elimina eventos.", listOf("Qué tengo hoy", "Qué tengo el viernes", "Crea un evento mañana a las 3 para estudiar", "Mueve mi reunión a las 4", "Elimina el evento de estudiar"), "Requiere conectar Google y confirmar eliminaciones.", requiresBackend = true, requiresInternet = true),
        FeatureHelp("web_search", "INFORMACIÓN", "Búsqueda web", "Busca información pública y actual en Internet.", listOf("Busca en internet qué pasó hoy en Guatemala", "Qué noticias hay hoy sobre inteligencia artificial", "Averigua cuándo sale la nueva versión de Android", "Investiga las noticias recientes de Guatemala", "Busca información actual sobre el dólar"), requiresBackend = true, requiresInternet = true),
        FeatureHelp("conversation", "INFORMACIÓN", "Conversación", "Haz preguntas, pide explicaciones o genera ideas.", listOf("Qué es la fotosíntesis", "Explícame qué es una API", "Cómo funciona un motor", "Quién escribió El Principito", "Dame ideas para organizar mi día"), requiresBackend = true, requiresInternet = true),
        FeatureHelp("contextual_memory", "INFORMACIÓN", "Memoria contextual", "Usa recuerdos explícitos únicamente cuando ayudan a la petición actual.", listOf("Cuál es mi color favorito", "Cómo se llama mi proyecto", "Qué recuerdas de mí", "Recuerda que prefiero YouTube Music", "Olvida mi bebida favorita"), "Los recuerdos no sustituyen permisos ni confirmaciones.", requiresBackend = true, requiresInternet = true),
        FeatureHelp("gmail", "INFORMACIÓN", "Gmail", "Consulta el correo de tu cuenta conectada.", listOf("Consulta mi correo", "Revisa mi correo", "Qué correos tengo", "Tengo correos nuevos", "Últimos correos"), requiresBackend = true, requiresInternet = true),
        FeatureHelp("flashlight", "DISPOSITIVO", "Linterna", "Enciende o apaga la linterna del teléfono.", listOf("Enciende la linterna", "Prende la linterna", "Activa la linterna", "Apaga la linterna", "Apaga el flash")),
        FeatureHelp("volume", "DISPOSITIVO", "Volumen", "Ajusta o silencia el volumen multimedia.", listOf("Sube el volumen", "Aumenta el volumen", "Baja el volumen", "Silencia el volumen", "Pon el teléfono en silencio")),
        FeatureHelp("battery", "DISPOSITIVO", "Batería", "Consulta el nivel actual de batería.", listOf("Cuánta carga tengo", "Qué porcentaje de batería tengo", "Cómo está mi batería", "Nivel de batería", "Dime mi batería")),
        FeatureHelp("apps", "DISPOSITIVO", "Aplicaciones", "Abre aplicaciones compatibles instaladas en el teléfono.", listOf("Abre YouTube", "Abre YouTube Music", "Abre Spotify", "Abre WhatsApp", "Inicia Spotify")),
        FeatureHelp("device_status", "DISPOSITIVO", "Estado del teléfono", "Consulta batería, conexión, almacenamiento, Bluetooth, volumen y reproducción localmente.", listOf("Cómo está mi teléfono", "Estoy conectado a Wi-Fi", "Cuánto espacio me queda", "Qué volumen tengo", "Qué canción está sonando")),
        FeatureHelp("navigation", "DISPOSITIVO", "Apps y navegación", "Abre apps, busca lugares y solicita indicaciones mediante Intents seguros.", listOf("Abre Instagram", "Busca gasolineras en Maps", "Llévame al Hospital Roosevelt", "Busca gatos en YouTube", "Abre configuración de Bluetooth")),
    )
}
