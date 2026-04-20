package org.example;

import com.nandbox.bots.api.Nandbox;
import com.nandbox.bots.api.NandboxClient;
import com.nandbox.bots.api.data.*;
import com.nandbox.bots.api.inmessages.*;
import com.nandbox.bots.api.outmessages.*;
import com.nandbox.bots.api.util.*;
import com.nandbox.bots.api.test.*;

import net.minidev.json.*;
import net.minidev.json.parser.JSONParser;

import org.example.CallbackAdapter;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Properties;

public class ExtensionCustomLogic extends CallbackAdapter {
    private Nandbox.Api api;

    private static final String API_BASE_URL = "http://api.weatherapi.com/v1/";

    private static class WeatherApiClient {
        private final String baseUrl;
        private final String apiKey;

        WeatherApiClient(String baseUrl, String apiKey) {
            this.baseUrl = baseUrl;
            this.apiKey = apiKey;
        }

        JSONObject current(String q) throws Exception {
            String endpoint = "current.json";
            String query = "key=" + enc(apiKey) + "&q=" + enc(q);
            String response = httpGet(baseUrl + endpoint + "?" + query);
            return parseJsonObject(response);
        }

        JSONObject forecast(String q, int days) throws Exception {
            if (days < 1) {
                days = 1;
            }
            if (days > 10) {
                days = 10;
            }
            String endpoint = "forecast.json";
            String query = "key=" + enc(apiKey) + "&q=" + enc(q) + "&days=" + days + "&aqi=no&alerts=no";
            String response = httpGet(baseUrl + endpoint + "?" + query);
            return parseJsonObject(response);
        }

        private static String enc(String s) throws UnsupportedEncodingException {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        }

        private static JSONObject parseJsonObject(String s) throws Exception {
            JSONParser p = new JSONParser(JSONParser.MODE_PERMISSIVE);
            Object obj = p.parse(s);
            if (obj instanceof JSONObject) {
                return (JSONObject) obj;
            }
            throw new Exception("Invalid JSON response");
        }

        private static String httpGet(String urlStr) throws Exception {
            HttpURLConnection conn = null;
            InputStream is = null;
            try {
                URL url = new URL(urlStr);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                conn.setUseCaches(false);

                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    is = conn.getInputStream();
                } else {
                    is = conn.getErrorStream();
                }

                String body = readAll(is);
                if (code < 200 || code >= 300) {
                    throw new Exception("HTTP " + code + ": " + body);
                }
                return body;
            } finally {
                if (is != null) {
                    try {
                        is.close();
                    } catch (IOException e) {
                    }
                }
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }

        private static String readAll(InputStream is) throws Exception {
            if (is == null) {
                return "";
            }
            BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        }
    }

    private final Object lock = new Object();
    private WeatherApiClient weatherClient;

    private WeatherApiClient getWeatherClient() {
        synchronized (lock) {
            if (weatherClient != null) {
                return weatherClient;
            }
            String key = null;
            try {
                Properties p = new Properties();
                FileInputStream in = new FileInputStream("weather.properties");
                try {
                    p.load(in);
                } finally {
                    try {
                        in.close();
                    } catch (IOException e) {
                    }
                }
                key = trimToNull(p.getProperty("weatherapi.key"));
                if (key == null) {
                    key = trimToNull(p.getProperty("key"));
                }
                if (key == null) {
                    key = trimToNull(p.getProperty("Token"));
                }
            } catch (Exception e) {
            }

            if (key == null) {
                key = "4e57492e251f4907834122714252304";
            }
            weatherClient = new WeatherApiClient(API_BASE_URL, key);
            return weatherClient;
        }
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() == 0 ? null : t;
    }

    public static void main(String[] args) throws Exception {
        String TOKEN = "";
        Properties properties = new Properties();
        try {
            FileInputStream input = new FileInputStream("token.properties");
            try {
                properties.load(input);
            } finally {
                try {
                    input.close();
                } catch (IOException e) {
                }
            }
            TOKEN = properties.getProperty("Token");
            System.out.println("Token: " + TOKEN);
        } catch (IOException e) {
            e.printStackTrace();
        }
        NandboxClient client = NandboxClient.get();
        client.connect(TOKEN, new ExtensionCustomLogic());
    }

    @Override
    public void onConnect(Nandbox.Api api) {
        this.api = api;
        getWeatherClient();
    }

    @Override
    public void onReceive(IncomingMessage incomingMsg) {
        if (incomingMsg == null || incomingMsg.getChat() == null) {
            return;
        }

        String chatId = incomingMsg.getChat().getId();
        String text = incomingMsg.getText();
        String reference = Utils.getUniqueId();
        String userId = (incomingMsg.getFrom() != null) ? incomingMsg.getFrom().getId() : null;
        String appId = incomingMsg.getAppId();
        Integer chatSettings = incomingMsg.getChatSettings();

        if (text == null) {
            return;
        }

        String t = text.trim();
        if (t.length() == 0) {
            return;
        }

        try {
            if (equalsAnyIgnoreCase(t, "/start", "start")) {
                sendHelp(chatId, reference, userId, chatSettings, appId);
                return;
            }

            if (equalsAnyIgnoreCase(t, "/help", "help")) {
                sendHelp(chatId, reference, userId, chatSettings, appId);
                return;
            }

            if (t.toLowerCase().startsWith("/weather") || t.toLowerCase().startsWith("weather")) {
                handleWeather(chatId, t, reference, userId, chatSettings, appId);
                return;
            }

            if (t.toLowerCase().startsWith("/forecast") || t.toLowerCase().startsWith("forecast")) {
                handleForecast(chatId, t, reference, userId, chatSettings, appId);
                return;
            }

            String msg = "I can help with weather. Try:\n" +
                    "/weather <city>\n" +
                    "/forecast <city> [days 1-10]\n" +
                    "/help";
            api.sendText(chatId, msg, reference, null, userId, 0, false, chatSettings, null, null, null, appId);
        } catch (Exception e) {
            String err = "Sorry, something went wrong while processing your request.";
            try {
                api.sendText(chatId, err, reference, null, userId, 0, false, chatSettings, null, null, null, appId);
            } catch (Exception ex) {
            }
        }
    }

    private void sendHelp(String chatId, String reference, String userId, Integer chatSettings, String appId) throws Exception {
        String msg = "Your Weather Ally: Stay Informed\n\n" +
                "Commands:\n" +
                "1) /weather <city or lat,long>  - current conditions\n" +
                "2) /forecast <city or lat,long> [days 1-10] - forecast\n\n" +
                "Examples:\n" +
                "/weather London\n" +
                "/forecast Cairo 3\n" +
                "/weather 30.0444,31.2357";
        api.sendText(chatId, msg, reference, null, userId, 0, false, chatSettings, null, null, null, appId);
    }

    private void handleWeather(String chatId, String text, String reference, String userId, Integer chatSettings, String appId) throws Exception {
        String arg = extractArgs(text);
        if (arg == null) {
            api.sendText(chatId, "Usage: /weather <city or lat,long>", reference, null, userId, 0, false, chatSettings, null, null, null, appId);
            return;
        }

        JSONObject json = getWeatherClient().current(arg);
        String formatted = formatCurrent(json);
        api.sendText(chatId, formatted, reference, null, userId, 0, false, chatSettings, null, null, null, appId);
    }

    private void handleForecast(String chatId, String text, String reference, String userId, Integer chatSettings, String appId) throws Exception {
        String argLine = extractArgs(text);
        if (argLine == null) {
            api.sendText(chatId, "Usage: /forecast <city or lat,long> [days 1-10]", reference, null, userId, 0, false, chatSettings, null, null, null, appId);
            return;
        }

        String q = argLine;
        int days = 3;

        String[] parts = splitBySpacesPreserveQuoted(argLine);
        if (parts != null && parts.length >= 2) {
            String last = parts[parts.length - 1];
            Integer maybeDays = tryParseInt(last);
            if (maybeDays != null) {
                days = maybeDays.intValue();
                q = join(parts, 0, parts.length - 1, " ");
            }
        }

        if (trimToNull(q) == null) {
            api.sendText(chatId, "Usage: /forecast <city or lat,long> [days 1-10]", reference, null, userId, 0, false, chatSettings, null, null, null, appId);
            return;
        }

        JSONObject json = getWeatherClient().forecast(q, days);
        String formatted = formatForecast(json);
        api.sendText(chatId, formatted, reference, null, userId, 0, false, chatSettings, null, null, null, appId);
    }

    private static String extractArgs(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim();
        int idx = t.indexOf(' ');
        if (idx < 0) {
            return null;
        }
        String args = t.substring(idx + 1).trim();
        return args.length() == 0 ? null : stripQuotes(args);
    }

    private static String stripQuotes(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() >= 2) {
            if ((t.charAt(0) == '"' && t.charAt(t.length() - 1) == '"') || (t.charAt(0) == '\'' && t.charAt(t.length() - 1) == '\'')) {
                return t.substring(1, t.length() - 1).trim();
            }
        }
        return t;
    }

    private static boolean equalsAnyIgnoreCase(String text, String a, String b) {
        if (text == null) {
            return false;
        }
        return text.equalsIgnoreCase(a) || text.equalsIgnoreCase(b);
    }

    private static Integer tryParseInt(String s) {
        if (s == null) {
            return null;
        }
        try {
            return Integer.valueOf(Integer.parseInt(s.trim()));
        } catch (Exception e) {
            return null;
        }
    }

    private static String safeStr(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String formatCurrent(JSONObject json) {
        if (json == null) {
            return "No data.";
        }
        if (json.containsKey("error")) {
            Object err = json.get("error");
            if (err instanceof JSONObject) {
                return "Error: " + safeStr(((JSONObject) err).get("message"));
            }
            return "Error: Unable to fetch weather.";
        }

        JSONObject loc = (JSONObject) json.get("location");
        JSONObject cur = (JSONObject) json.get("current");
        if (loc == null || cur == null) {
            return "Unexpected response.";
        }

        JSONObject cond = (JSONObject) cur.get("condition");

        String name = safeStr(loc.get("name"));
        String region = safeStr(loc.get("region"));
        String country = safeStr(loc.get("country"));
        String localtime = safeStr(loc.get("localtime"));

        String tempC = safeStr(cur.get("temp_c"));
        String feelsC = safeStr(cur.get("feelslike_c"));
        String humidity = safeStr(cur.get("humidity"));
        String windKph = safeStr(cur.get("wind_kph"));
        String windDir = safeStr(cur.get("wind_dir"));
        String isDay = safeStr(cur.get("is_day"));
        String condition = cond == null ? "" : safeStr(cond.get("text"));

        StringBuilder sb = new StringBuilder();
        sb.append("Current Weather\n");
        sb.append(name);
        if (region.length() > 0) {
            sb.append(", ").append(region);
        }
        if (country.length() > 0) {
            sb.append(", ").append(country);
        }
        sb.append("\n");
        if (localtime.length() > 0) {
            sb.append("Local time: ").append(localtime).append("\n");
        }
        if (condition.length() > 0) {
            sb.append("Condition: ").append(condition).append("\n");
        }
        sb.append("Temperature: ").append(tempC).append("°C");
        if (feelsC.length() > 0) {
            sb.append(" (feels ").append(feelsC).append("°C)");
        }
        sb.append("\n");
        if (humidity.length() > 0) {
            sb.append("Humidity: ").append(humidity).append("%\n");
        }
        if (windKph.length() > 0) {
            sb.append("Wind: ").append(windKph).append(" kph");
            if (windDir.length() > 0) {
                sb.append(" ").append(windDir);
            }
            sb.append("\n");
        }
        if (isDay.length() > 0) {
            sb.append("Daylight: ").append("1".equals(isDay) ? "Day" : "Night");
        }
        return sb.toString().trim();
    }

    private static String formatForecast(JSONObject json) {
        if (json == null) {
            return "No data.";
        }
        if (json.containsKey("error")) {
            Object err = json.get("error");
            if (err instanceof JSONObject) {
                return "Error: " + safeStr(((JSONObject) err).get("message"));
            }
            return "Error: Unable to fetch forecast.";
        }

        JSONObject loc = (JSONObject) json.get("location");
        JSONObject forecast = (JSONObject) json.get("forecast");
        if (loc == null || forecast == null) {
            return "Unexpected response.";
        }

        JSONArray days = (JSONArray) forecast.get("forecastday");
        String name = safeStr(loc.get("name"));
        String region = safeStr(loc.get("region"));
        String country = safeStr(loc.get("country"));

        StringBuilder sb = new StringBuilder();
        sb.append("Forecast\n");
        sb.append(name);
        if (region.length() > 0) {
            sb.append(", ").append(region);
        }
        if (country.length() > 0) {
            sb.append(", ").append(country);
        }
        sb.append("\n\n");

        if (days == null || days.size() == 0) {
            sb.append("No forecast days available.");
            return sb.toString().trim();
        }

        for (int i = 0; i < days.size(); i++) {
            Object dObj = days.get(i);
            if (!(dObj instanceof JSONObject)) {
                continue;
            }
            JSONObject d = (JSONObject) dObj;
            String date = safeStr(d.get("date"));
            JSONObject day = (JSONObject) d.get("day");
            if (day == null) {
                continue;
            }
            String maxC = safeStr(day.get("maxtemp_c"));
            String minC = safeStr(day.get("mintemp_c"));
            String avgC = safeStr(day.get("avgtemp_c"));
            String rainChance = safeStr(day.get("daily_chance_of_rain"));
            String snowChance = safeStr(day.get("daily_chance_of_snow"));
            JSONObject cond = (JSONObject) day.get("condition");
            String condition = cond == null ? "" : safeStr(cond.get("text"));

            sb.append(date);
            if (condition.length() > 0) {
                sb.append(" - ").append(condition);
            }
            sb.append("\n");
            sb.append("  ").append("Min: ").append(minC).append("°C");
            sb.append(", Max: ").append(maxC).append("°C");
            if (avgC.length() > 0) {
                sb.append(", Avg: ").append(avgC).append("°C");
            }
            sb.append("\n");
            if (rainChance.length() > 0) {
                sb.append("  Chance of rain: ").append(rainChance).append("%\n");
            }
            if (snowChance.length() > 0 && !"0".equals(snowChance)) {
                sb.append("  Chance of snow: ").append(snowChance).append("%\n");
            }
            if (i != days.size() - 1) {
                sb.append("\n");
            }
        }

        return sb.toString().trim();
    }

    private static String[] splitBySpacesPreserveQuoted(String s) {
        if (s == null) {
            return new String[0];
        }
        s = s.trim();
        if (s.length() == 0) {
            return new String[0];
        }
        java.util.ArrayList list = new java.util.ArrayList();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        char quote = 0;

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inQuote) {
                if (c == quote) {
                    inQuote = false;
                } else {
                    cur.append(c);
                }
            } else {
                if (c == '\'' || c == '"') {
                    inQuote = true;
                    quote = c;
                } else if (Character.isWhitespace(c)) {
                    if (cur.length() > 0) {
                        list.add(cur.toString());
                        cur.setLength(0);
                    }
                } else {
                    cur.append(c);
                }
            }
        }
        if (cur.length() > 0) {
            list.add(cur.toString());
        }

        String[] arr = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            arr[i] = (String) list.get(i);
        }
        return arr;
    }

    private static String join(String[] arr, int start, int endExclusive, String sep) {
        if (arr == null) {
            return "";
        }
        if (start < 0) {
            start = 0;
        }
        if (endExclusive > arr.length) {
            endExclusive = arr.length;
        }
        if (start >= endExclusive) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < endExclusive; i++) {
            if (i > start) {
                sb.append(sep);
            }
            sb.append(arr[i]);
        }
        return sb.toString();
    }

    @Override
    public void onReceive(JSONObject obj) {
        if (obj == null) {
            return;
        }
        if (obj.containsKey("message") || obj.containsKey("chat") || obj.containsKey("from")) {
            return;
        }
    }

    @Override
    public void onClose() {
    }

    @Override
    public void onError() {
    }

    @Override
    public void onChatMenuCallBack(ChatMenuCallback chatMenuCallback) {
    }

    @Override
    public void onInlineMessageCallback(InlineMessageCallback inlineMsgCallback) {
    }

    @Override
    public void onMessagAckCallback(MessageAck msgAck) {
    }

    @Override
    public void onUserJoinedBot(User user) {
    }

    @Override
    public void onChatMember(ChatMember chatMember) {
    }

    @Override
    public void onChatAdministrators(ChatAdministrators chatAdministrators) {
    }

    @Override
    public void userStartedBot(User user) {
    }

    @Override
    public void onMyProfile(User user) {
    }

    @Override
    public void onProductDetail(ProductItemResponse productItem) {
    }

    @Override
    public void onCollectionProduct(GetProductCollectionResponse collectionProduct) {
    }

    @Override
    public void listCollectionItemResponse(ListCollectionItemResponse collections) {
    }

    @Override
    public void onUserDetails(User user, String appId) {
    }

    @Override
    public void userStoppedBot(User user) {
    }

    @Override
    public void userLeftBot(User user) {
    }

    @Override
    public void permanentUrl(PermanentUrl permenantUrl) {
    }

    @Override
    public void onChatDetails(Chat chat, String appId) {
    }

    @Override
    public void onInlineSearh(InlineSearch inlineSearch) {
    }

    @Override
    public void onBlackListPattern(Pattern pattern) {
    }

    @Override
    public void onWhiteListPattern(Pattern pattern) {
    }

    @Override
    public void onBlackList(BlackList blackList) {
    }

    @Override
    public void onDeleteBlackList(List_ak blackList) {
    }

    @Override
    public void onWhiteList(WhiteList whiteList) {
    }

    @Override
    public void onDeleteWhiteList(List_ak whiteList) {
    }

    @Override
    public void onScheduleMessage(IncomingMessage incomingScheduleMsg) {
    }

    @Override
    public void onWorkflowDetails(WorkflowDetails workflowDetails) {
    }

    @Override
    public void onCreateChat(Chat chat) {
    }

    @Override
    public void onMenuCallBack(MenuCallback menuCallback) {
    }
}
