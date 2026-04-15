package com.gnssrtk.app.data.export

import com.gnssrtk.app.domain.model.FixType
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
class KmlWriter @Inject constructor() {

    fun write(positions: List<GnssPosition>, file: File) {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        FileWriter(file).use { w ->
            w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            w.write("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n")
            w.write("<Document>\n")
            w.write("  <name>GNSS RTK Track</name>\n")

            // Styles per fix type
            for (fix in FixType.entries) {
                val color = when (fix) {
                    FixType.NONE -> "ff0000ff"
                    FixType.SPP -> "ff00ffff"
                    FixType.DGNSS -> "ff00ff00"
                    FixType.RTK_FLOAT -> "ffff8000"
                    FixType.RTK_FIX -> "ff00ff00"
                }
                w.write("  <Style id=\"${fix.name}\">\n")
                w.write("    <IconStyle><color>$color</color><scale>0.5</scale></IconStyle>\n")
                w.write("    <LineStyle><color>$color</color><width>2</width></LineStyle>\n")
                w.write("  </Style>\n")
            }

            // Track line
            w.write("  <Placemark>\n")
            w.write("    <name>Track</name>\n")
            w.write("    <LineString>\n")
            w.write("      <altitudeMode>absolute</altitudeMode>\n")
            w.write("      <coordinates>\n")
            for (pos in positions) {
                w.write("        ${pos.longitude},${pos.latitude},${pos.altitude}\n")
            }
            w.write("      </coordinates>\n")
            w.write("    </LineString>\n")
            w.write("  </Placemark>\n")

            // Individual points
            for (pos in positions) {
                w.write("  <Placemark>\n")
                w.write("    <styleUrl>#${pos.fixType.name}</styleUrl>\n")
                w.write("    <TimeStamp><when>${sdf.format(Date(pos.timestamp))}</when></TimeStamp>\n")
                w.write("    <Point><coordinates>${pos.longitude},${pos.latitude},${pos.altitude}</coordinates></Point>\n")
                w.write("  </Placemark>\n")
            }

            w.write("</Document>\n")
            w.write("</kml>\n")
        }
    }
}
