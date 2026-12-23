package app.kino

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom

data class SharedFolder(val uri: Uri, val name: String) {
    /** Volume id from the Storage Access Framework, "primary" for the phone itself. */
    val isDrive: Boolean get() = !volumeOf(uri).let { it == "primary" || it == "home" }

    companion object {
        fun volumeOf(uri: Uri): String =
            runCatching { android.provider.DocumentsContract.getTreeDocumentId(uri) }.getOrDefault("").substringBefore(':')
    }
}

data class Prefs(
    val passwordRequired: Boolean,
    val password: String,
    val secret: ByteArray,
    val phoneVideos: Boolean,
    val folders: List<SharedFolder>,
    val networkName: String,
    val port: Int,
    /** Minutes without a film before the server turns itself off; 0 = never. */
    val autoOffMinutes: Int,
    val running: Boolean,
) {
    // ByteArray compares by identity; the generated equals would make every update look like a change.
    override fun equals(other: Any?) = other is Prefs && toList() == other.toList()
    override fun hashCode() = toList().hashCode()
    private fun toList() = listOf(passwordRequired, password, secret.toList(), phoneVideos, folders, networkName, port, autoOffMinutes, running)
}

/** Stored in the app's private directory, which other apps can't read and which is excluded from backups. */
class Settings(context: Context) {
    private val store = context.getSharedPreferences("kino", Context.MODE_PRIVATE)
    private val state: MutableStateFlow<Prefs>

    init {
        if (!store.contains(SECRET)) store.edit {
            putString(SECRET, newSecret())
            putString(PASSWORD, suggestPassword())
        }
        state = MutableStateFlow(read())
    }

    val flow: StateFlow<Prefs> = state.asStateFlow()
    val value: Prefs get() = state.value

    private fun read() = Prefs(
        passwordRequired = store.getBoolean(REQUIRED, true),
        password = store.getString(PASSWORD, null).orEmpty(),
        secret = Base64.decode(store.getString(SECRET, ""), Base64.NO_WRAP),
        phoneVideos = store.getBoolean(PHONE, false),
        folders = store.getString(FOLDERS, "").orEmpty().lines().filter { '\t' in it }
            .map { SharedFolder(it.substringBefore('\t').toUri(), it.substringAfter('\t')) },
        networkName = store.getString(NAME, null) ?: "kino",
        port = store.getInt(PORT, 8080),
        autoOffMinutes = store.getInt(AUTO_OFF, 120),
        running = store.getBoolean(RUNNING, false),
    )

    private fun write(block: android.content.SharedPreferences.Editor.() -> Unit) {
        store.edit { block() }
        state.value = read()
    }

    fun setPasswordRequired(on: Boolean) = write { putBoolean(REQUIRED, on) }

    /** A new secret invalidates every session, QR code and player link. */
    fun setPassword(password: String) = write { putString(PASSWORD, password); putString(SECRET, newSecret()) }
    fun signOutEveryone() = write { putString(SECRET, newSecret()) }
    fun setPhoneVideos(on: Boolean) = write { putBoolean(PHONE, on) }
    fun setNetworkName(name: String) = write { putString(NAME, name) }
    fun setPort(port: Int) = write { putInt(PORT, port) }
    fun setAutoOff(minutes: Int) = write { putInt(AUTO_OFF, minutes) }
    fun setRunning(on: Boolean) = write { putBoolean(RUNNING, on) }

    fun addFolder(uri: Uri, name: String): SharedFolder {
        val clean = name.replace(Regex("[\\t\\n\\r/]"), " ").trim().trimStart('.').ifEmpty { "SSD" }
        val taken = value.folders.map { it.name }.toSet()
        val unique = generateSequence(1) { it + 1 }.map { if (it == 1) clean else "$clean ($it)" }.first { it !in taken }
        return SharedFolder(uri, unique).also { saveFolders(value.folders + it) }
    }

    fun setFolders(folders: List<SharedFolder>) = saveFolders(folders)
    private fun saveFolders(f: List<SharedFolder>) = write { putString(FOLDERS, f.joinToString("\n") { "${it.uri}\t${it.name}" }) }

    companion object {
        private const val REQUIRED = "passwordRequired"
        private const val PASSWORD = "password"
        private const val SECRET = "secret"
        private const val PHONE = "phoneVideos"
        private const val FOLDERS = "folders"
        private const val NAME = "networkName"
        private const val PORT = "port"
        private const val AUTO_OFF = "autoOff"
        private const val RUNNING = "running"
        private val random = SecureRandom()

        /** Short lower-case words without umlauts, easy to type on any keyboard. */
        private val words = ("anker atlas banane bingo bravo cello delta dino disco echo eule falke fuchs gecko gitarre gold hafen " +
            "igel iris jazz jumbo kaktus karma kiwi koala komet lama lava lotus luna mango melone metro mond muffin nova " +
            "oase opal orbit orion panda papaya pinguin piano polar quiz radio rakete robo rubin safari samba sofa sonne " +
            "tango tiger tulpe turbo vanille vega wal wolke yoga zebra zoo").split(' ')

        fun suggestPassword(): String =
            List(3) { words[random.nextInt(words.size)] }.joinToString("-") + "-" + (10 + random.nextInt(90))

        private fun newSecret() = Base64.encodeToString(ByteArray(32).also(random::nextBytes), Base64.NO_WRAP)
    }
}
