package app.kino.server

/** Just enough WebDAV (class 1, read-only) for Infuse and other players to browse the library. */
internal class WebDav(private val library: Library) {
    fun options() = Response(200).with("DAV", "1").with("Allow", "OPTIONS, GET, HEAD, PROPFIND")

    fun hint() = Response.text(200, "WebDAV: Infuse > Add share > WebDAV > this address, path /dav")

    fun propfind(r: Request): Response {
        val prefixed = r.path.firstOrNull() == "dav"
        val base = if (prefixed) "/dav" else ""
        val path = if (prefixed) r.path.drop(1) else r.path
        val self = library.find(path) ?: throw HttpError(404, "not found")
        val out = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<D:multistatus xmlns:D=\"DAV:\">")
        entry(out, base, path, self)
        if (self.isDir && r.header("depth") != "0") {
            library.list(path).orEmpty()
                .filter { it.available && (it.isDir || Types.isShared(it.name)) }
                .sortedWith(compareBy(NaturalOrder) { it.name })
                .forEach { entry(out, base, path + it.name, it) }
        }
        out.append("</D:multistatus>")
        return Response.text(207, out.toString(), "application/xml; charset=utf-8")
    }

    private fun entry(out: StringBuilder, base: String, path: List<String>, e: Entry) {
        val href = base + "/" + encodePath(path) + if (e.isDir && path.isNotEmpty()) "/" else ""
        out.append("<D:response><D:href>").append(xml(href)).append("</D:href><D:propstat><D:prop><D:displayname>")
            .append(xml(e.name.ifEmpty { "Kino" })).append("</D:displayname>")
        if (e.isDir) {
            out.append("<D:resourcetype><D:collection/></D:resourcetype>")
        } else {
            out.append("<D:resourcetype/><D:getcontentlength>").append(e.size).append("</D:getcontentlength>")
                .append("<D:getcontenttype>").append(Types.mime(e.name)).append("</D:getcontenttype>")
        }
        if (e.modified > 0) out.append("<D:getlastmodified>").append(httpDate(e.modified)).append("</D:getlastmodified>")
        out.append("</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>")
    }

    private fun xml(s: String) = buildString {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            else -> if (c >= ' ') append(c)
        }
    }
}
