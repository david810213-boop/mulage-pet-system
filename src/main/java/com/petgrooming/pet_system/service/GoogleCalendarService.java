package com.petgrooming.pet_system.service;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.CalendarScopes;
import com.google.api.services.calendar.model.EventDateTime;
import com.google.auth.http.HttpCredentialsAdapter;
import com.google.auth.oauth2.GoogleCredentials;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.repository.PetRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Collections;
import java.util.stream.Collectors;

/**
 * Google 日曆串接——店家一個共用 Google 日曆帳號，
 * 預約「已確認」時自動同步一筆日曆事件，取消時自動刪除。
 *
 * 跟 CloudinaryService、LineMessagingService 用同一套「還沒設定好就優雅跳過」
 * 的原則：GOOGLE_CALENDAR_SERVICE_ACCOUNT_JSON_BASE64 或 GOOGLE_CALENDAR_ID
 * 沒設定的話，這個服務的所有方法都直接跳過、只記一行 log，不會拋例外、
 * 不會讓系統啟動失敗、更不會擋住預約本身的建立/確認/取消流程——日曆同步
 * 只是錦上添花的功能，絕對不能因為它失敗就讓顧客訂不到、店家排不進單。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class GoogleCalendarService {

    private static final int NOTE_MAX_LENGTH = 20;

    private final PetRepository petRepository;
    private final StoreProfileService storeProfileService;

    @Value("${google.calendar.service-account-json-base64:}")
    private String serviceAccountJsonBase64;

    // 初始化時會在 synchronized 區塊內去掉前後空白，之後在其他執行緒讀取，所以宣告 volatile
    @Value("${google.calendar.calendar-id:}")
    private volatile String calendarId;

    private Calendar calendarClient; // 延遲初始化，第一次真正用到才建立
    private boolean initAttempted = false;
    private boolean available = false;

    private synchronized boolean ensureInitialized() {
        if (initAttempted) return available;
        initAttempted = true;

        if (serviceAccountJsonBase64 == null || serviceAccountJsonBase64.isBlank()
                || calendarId == null || calendarId.isBlank()) {
            log.info("[Google日曆] 尚未設定 GOOGLE_CALENDAR_SERVICE_ACCOUNT_JSON_BASE64 / "
                    + "GOOGLE_CALENDAR_ID，日曆同步功能停用（不影響預約本身的所有功能）");
            return false;
        }

        // Railway 貼上環境變數時，值的結尾可能夾帶換行或空白，
        // 日曆 ID 帶到換行會讓 Google API 回 404（網址變成 ...gmail.com%0A），
        // 所以兩個值一律先去掉前後空白；Base64 改用 MIME 解碼器，中間夾到換行也能解。
        calendarId = calendarId.trim();
        serviceAccountJsonBase64 = serviceAccountJsonBase64.trim();

        try {
            byte[] jsonBytes = Base64.getMimeDecoder().decode(serviceAccountJsonBase64);
            GoogleCredentials credentials = GoogleCredentials
                    .fromStream(new ByteArrayInputStream(jsonBytes))
                    .createScoped(Collections.singleton(CalendarScopes.CALENDAR));

            calendarClient = new Calendar.Builder(
                    GoogleNetHttpTransport.newTrustedTransport(),
                    GsonFactory.getDefaultInstance(),
                    new HttpCredentialsAdapter(credentials))
                    .setApplicationName("pet-system")
                    .build();

            available = true;
            log.info("[Google日曆] 初始化成功，日曆同步功能已啟用");
        } catch (Exception e) {
            // 憑證格式錯誤、Base64 解碼失敗、網路問題等，都在這裡攔下來，
            // 絕對不能讓這個初始化失敗往外傳，影響到呼叫端（AppointmentService）的正常運作。
            log.warn("[Google日曆] 初始化失敗，日曆同步功能停用：{}", e.getMessage());
            available = false;
        }
        return available;
    }

    /**
     * 建立或更新這筆預約對應的日曆事件。appointment.googleCalendarEventId
     * 已經有值（代表之前同步過）就用 update，否則建立新事件並把新的 eventId
     * 存回 appointment（呼叫端負責 save）。
     *
     * 任何錯誤都在這裡吞掉、記 log，不會往外拋——見類別註解的說明。
     */
    public void syncEvent(Appointment appointment) {
        if (!ensureInitialized()) return;

        try {
            var event = new com.google.api.services.calendar.model.Event();
            event.setSummary(buildTitle(appointment));
            event.setDescription(buildDescription(appointment));

            ZoneId zone = ZoneId.of("Asia/Taipei");
            var startDateTime = appointment.getDate().atTime(appointment.getStartTime()).atZone(zone);
            var endDateTime = appointment.getDate().atTime(appointment.getEndTime()).atZone(zone);

            event.setStart(new EventDateTime()
                    .setDateTime(new com.google.api.client.util.DateTime(startDateTime.toInstant().toEpochMilli()))
                    .setTimeZone("Asia/Taipei"));
            event.setEnd(new EventDateTime()
                    .setDateTime(new com.google.api.client.util.DateTime(endDateTime.toInstant().toEpochMilli()))
                    .setTimeZone("Asia/Taipei"));

            if (appointment.getGoogleCalendarEventId() == null) {
                var created = calendarClient.events().insert(calendarId, event).execute();
                appointment.setGoogleCalendarEventId(created.getId());
                log.info("[Google日曆] 已建立事件，預約 #{} → eventId {}", appointment.getId(), created.getId());
            } else {
                calendarClient.events().update(calendarId, appointment.getGoogleCalendarEventId(), event).execute();
                log.info("[Google日曆] 已更新事件，預約 #{}", appointment.getId());
            }
        } catch (Exception e) {
            log.warn("[Google日曆] 同步事件失敗（預約 #{} 仍正常，不受影響）：{}", appointment.getId(), e.getMessage());
        }
    }

    /** 取消預約時，把對應的日曆事件一併刪除。找不到/已經刪過也不當錯誤處理。 */
    /** 依事件 ID 刪除，回傳是否成功；預約上的事件 ID 已清掉之後（會員匿名化）用這支。 */
    public boolean deleteEventById(String eventId) {
        if (!ensureInitialized()) {
            return false;
        }
        try {
            calendarClient.events().delete(calendarId, eventId).execute();
            return true;
        } catch (IOException | RuntimeException e) {
            log.warn("[Google日曆] 刪除事件失敗：{}", e.getMessage());
            return false;
        }
    }

    public void deleteEvent(Appointment appointment) {
        if (!ensureInitialized()) return;
        if (appointment.getGoogleCalendarEventId() == null) return;

        try {
            calendarClient.events().delete(calendarId, appointment.getGoogleCalendarEventId()).execute();
            log.info("[Google日曆] 已刪除事件，預約 #{}", appointment.getId());
        } catch (Exception e) {
            log.warn("[Google日曆] 刪除事件失敗（預約 #{} 取消本身仍正常，不受影響）：{}",
                    appointment.getId(), e.getMessage());
        }
    }

    // 標題格式照店家原本手寫日曆的習慣：時間/品種/毛孩名（顧客）/內部備註，例如「11am/貴賓/miso（王小明）/大美容bc」
    private String buildTitle(Appointment appointment) {
        return formatTitle(appointment.getStartTime(), findBreed(appointment), appointment.getPetType(),
                appointment.getPetName(), appointment.getUser().getName(), appointment.getInternalNote());
    }

    // 預約只存毛孩名字的快照，品種要回毛孩檔案查；同名毛孩取第一隻未刪除的
    private String findBreed(Appointment appointment) {
        if (appointment.getUser() == null || appointment.getUser().getId() == null) return null;
        String petName = appointment.getPetName() == null ? "" : appointment.getPetName().trim();
        return petRepository.findByOwnerId(appointment.getUser().getId()).stream()
                .filter(p -> !p.isDeleted() && p.getName() != null && p.getName().trim().equals(petName))
                .map(Pet::getBreed)
                .filter(b -> b != null && !b.isBlank())
                .findFirst()
                .orElse(null);
    }

    static String formatTitle(LocalTime start, String breed, String petType, String petName,
                              String ownerName, String internalNote) {
        StringBuilder sb = new StringBuilder(formatTime(start));
        String kind = breed != null && !breed.isBlank() ? breed.trim()
                : "DOG".equalsIgnoreCase(petType) ? "狗"
                : "CAT".equalsIgnoreCase(petType) ? "貓" : null;
        if (kind != null) sb.append('/').append(kind);
        sb.append('/').append(petName == null ? "" : petName.trim());
        if (ownerName != null && !ownerName.isBlank()) sb.append('（').append(ownerName.trim()).append('）');
        String note = firstLine(internalNote);
        if (note != null) sb.append('/').append(note);
        return sb.toString();
    }

    static String formatTime(LocalTime t) {
        int hour12 = t.getHour() % 12 == 0 ? 12 : t.getHour() % 12;
        String suffix = t.getHour() < 12 ? "am" : "pm";
        return t.getMinute() == 0 ? hour12 + suffix : hour12 + ":" + String.format("%02d", t.getMinute()) + suffix;
    }

    // 日曆格子很窄，只放內部備註的第一行；完整備註仍在事件說明裡
    private static String firstLine(String note) {
        if (note == null) return null;
        for (String line : note.split("\\R")) {
            String s = line.trim();
            if (!s.isEmpty()) {
                return s.length() > NOTE_MAX_LENGTH ? s.substring(0, NOTE_MAX_LENGTH) + "…" : s;
            }
        }
        return null;
    }

    private String buildDescription(Appointment appointment) {
        StringBuilder sb = new StringBuilder();
        if (appointment.getSelectedItems() != null && !appointment.getSelectedItems().isEmpty()) {
            String items = appointment.getSelectedItems().stream()
                    .map(GroomingItem::getName)
                    .collect(Collectors.joining("、"));
            sb.append("服務項目：").append(items).append("\n");
        }
        if (appointment.isFirstVisitAssessment() && !appointment.isCheckinOrderConfirmed()) {
            // 初次預約沒有選項目，到店後開單報價
            sb.append("服務項目：初次・現場評估（到店後開單報價）\n");
        } else {
            sb.append("金額：$").append(appointment.getTotalAmount()).append("\n");
        }
        if (appointment.getUser().getPhone() != null) {
            sb.append("聯絡電話：").append(appointment.getUser().getPhone()).append("\n");
        }
        if (appointment.getInternalNote() != null && !appointment.getInternalNote().isBlank()) {
            sb.append("內部備注：").append(appointment.getInternalNote()).append("\n");
        }
        sb.append("（此事件由" + storeProfileService.current().getShortName() + "預約系統自動同步）");
        return sb.toString();
    }
}
