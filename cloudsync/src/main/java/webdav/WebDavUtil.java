package webdav;

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class WebDavUtil {

    private static final DateFormat[] DATE_FORMATS = {
            new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.ENGLISH),
            new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH),
            new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ENGLISH),
            new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ENGLISH)
    };

    static {
        for (DateFormat format : DATE_FORMATS) {
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
        }
    }

    public static Date parseDate(String dateString) {
        if (dateString == null || dateString.isEmpty()) {
            return null;
        }

        for (DateFormat format : DATE_FORMATS) {
            try {
                return format.parse(dateString);
            } catch (ParseException e) {
                // 尝试下一个格式
            }
        }

        return null;
    }
}
