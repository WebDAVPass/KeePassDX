package webdav;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

public class PropfindXmlParser {

    public List<Response> parse(Reader reader) throws XmlPullParserException, IOException {
        XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
        XmlPullParser parser = factory.newPullParser();
        parser.setInput(reader);

        List<Response> responses = new ArrayList<>();
        Response currentResponse = null;
        Response.PropStat currentPropStat = null;
        Response.PropStat.Prop currentProp = null;

        int eventType = parser.getEventType();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            String tagName = parser.getName();
            // 移除命名空间前缀
            if (tagName != null && tagName.contains(":")) {
                tagName = tagName.substring(tagName.indexOf(":") + 1);
            }
            switch (eventType) {
                case XmlPullParser.START_TAG:
                    if ("response".equals(tagName)) {
                        currentResponse = new Response();
                    } else if (currentResponse != null && "href".equals(tagName)) {
                        currentResponse.href = parser.nextText();
                    } else if (currentResponse != null && "propstat".equals(tagName)) {
                        currentPropStat = new Response.PropStat();
                    } else if (currentPropStat != null && "prop".equals(tagName)) {
                        currentProp = new Response.PropStat.Prop();
                    } else if (currentProp != null) {
                        if ("displayname".equals(tagName)) {
                            currentProp.DisplayName = parser.nextText();
                        } else if ("getlastmodified".equals(tagName)) {
                            currentProp.LastModified = parser.nextText();
                        } else if ("getcontentlength".equals(tagName)) {
                            currentProp.ContentLength = parser.nextText();
                        } else if ("resourcetype".equals(tagName)) {
                            // 检查是否是集合
                            int resTypeEventType = parser.next();
                            while (resTypeEventType != XmlPullParser.END_TAG || !"resourcetype".equals(parser.getName())) {
                                if (resTypeEventType == XmlPullParser.START_TAG) {
                                    String resTagName = parser.getName();
                                    // 移除命名空间前缀
                                    if (resTagName != null && resTagName.contains(":")) {
                                        resTagName = resTagName.substring(resTagName.indexOf(":") + 1);
                                    }
                                    if ("collection".equals(resTagName)) {
                                        currentProp.IsCollection = true;
                                    }
                                }
                                resTypeEventType = parser.next();
                            }
                        }
                    } else if (currentPropStat != null && "status".equals(tagName)) {
                        currentPropStat.Status = parser.nextText();
                    }
                    break;
                case XmlPullParser.END_TAG:
                    if ("prop".equals(tagName) && currentProp != null) {
                        currentPropStat.setProp(currentProp);
                        currentProp = null;
                    } else if ("propstat".equals(tagName) && currentPropStat != null) {
                        currentResponse.addPropStat(currentPropStat);
                        currentPropStat = null;
                    } else if ("response".equals(tagName) && currentResponse != null) {
                        responses.add(currentResponse);
                        currentResponse = null;
                    }
                    break;
            }
            eventType = parser.next();
        }

        return responses;
    }

    public static class Response {
        public String href;
        private List<PropStat> propStats = new ArrayList<>();

        public void addPropStat(PropStat propStat) {
            propStats.add(propStat);
        }

        public PropStat.Prop getOkProp() {
            for (PropStat propStat : propStats) {
                if (propStat.Status.contains("200 OK")) {
                    return propStat.getProp();
                }
            }
            return null;
        }

        public static class PropStat {
            public String Status;
            private Prop prop;

            public void setProp(Prop prop) {
                this.prop = prop;
            }

            public Prop getProp() {
                return prop;
            }

            public static class Prop {
                public String DisplayName;
                public String LastModified;
                public String ContentLength;
                public boolean IsCollection = false;
            }
        }
    }
}
