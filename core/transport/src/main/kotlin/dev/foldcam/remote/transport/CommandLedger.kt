package dev.foldcam.remote.transport

private const val REMEMBERED_COMMANDS = 64

/** Menjalankan tiap ID perintah sekali; ID yang diulang mendapat hasil pertamanya. */
class CommandLedger {
    private val results =
        object : LinkedHashMap<String, String?>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>) = size > REMEMBERED_COMMANDS
        }

    /** [run] mengembalikan alasan gagal, atau null bila berhasil. */
    @Synchronized
    fun runOnce(
        id: String,
        run: () -> String?,
    ): String? {
        if (!results.containsKey(id)) results[id] = run()
        return results[id]
    }
}
