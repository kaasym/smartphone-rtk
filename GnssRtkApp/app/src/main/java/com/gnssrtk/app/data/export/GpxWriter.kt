package com.gnssrtk.app.data.export

import com.gnssrtk.app.domain.model.GnssPosition
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GpxWriter @Inject constructor() {

    fun write(positions: List<GnssPosition>, file: File) {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        FileWriter(file).use { w ->
            w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            w.write("<gpx version=\"1.1\" creator=\"GnssRtkApp\"\n")
            w.write("  xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
            w.write("  <trk>\n")
            w.write("    <name>GNSS RTK Track</name>\n")
            w.write("    <trkseg>\n")

            for (pos in positions) {
                w.write(String.format(
                    Locale.US,
                    "      <trkpt lat=\"%.9f\" lon=\"%.9f\">\n",
                    pos.latitude, pos.longitude
                ))
                w.write(String.format(Locale.US, "        <ele>%.2f</ele>\n", pos.altitude))
                w.write("        <time>${sdf.format(Date(pos.timestamp))}</time>\n")
                w.write(String.format(Locale.US, "        <hdop>%.1f</hdop>\n", pos.hdop))
                w.write("        <fix>${pos.fixType.name.lowercase()}</fix>\n")
                w.write(String.format(Locale.US, "        <sat>%d</sat>\n", pos.satellitesUsed))
                w.write("        <extensions>\n")
                w.write(String.format(Locale.US, "          <accuracy>%.2f</accuracy>\n", pos.accuracy))
                w.write("          <fixType>${pos.fixType.label}</fixType>\n")
                w.write("        </extensions>\n")
                w.write("      </trkpt>\n")
            }

            w.write("    </trkseg>\n")
            w.write("  </trk>\n")
            w.write("</gpx>\n")
        }
    }
}
