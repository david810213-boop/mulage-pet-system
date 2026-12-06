package com.petgrooming.pet_system.service.assistant;

import com.petgrooming.pet_system.config.AssistantSettings;
import com.petgrooming.pet_system.dto.AssistantLogView;
import com.petgrooming.pet_system.dto.AssistantUsageView;
import com.petgrooming.pet_system.model.AssistantMessage;
import com.petgrooming.pet_system.repository.AssistantMessageRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 後台抽查慕馬的對話與本月花費。 */
@Service
@RequiredArgsConstructor
public class AssistantReviewService {

    private static final int REVIEW_DAYS = 14;
    public static final int PAGE_SIZE = 50;

    private final AssistantSettings settings;
    private final AssistantMessageRepository repository;

    /** Anthropic 以美金計費，後台另外換算台幣給店長參考；匯率用固定值估算，不即時查詢。 */
    @Value("${assistant.usd-to-twd:32}")
    private double usdToTwd;

    /** 最近 REVIEW_DAYS 天的對話，分頁查；page 從 0 算起。 */
    @Transactional(readOnly = true)
    public Page<AssistantLogView> recentLogs(int page) {
        return repository.findForReview(LocalDate.now().minusDays(REVIEW_DAYS).atStartOfDay(),
                        PageRequest.of(Math.max(page, 0), PAGE_SIZE))
                .map(m -> new AssistantLogView(m.getCreatedAt(), m.getUser().getName(),
                        AssistantMessage.ROLE_USER.equals(m.getRole()), shown(m), m.getPage(),
                        m.getCostUsd(), m.isFallback()));
    }

    /** 慕馬的回答照顧客看到的樣子顯示：去掉按鈕標記，按鈕名稱列在後面。 */
    private static String shown(AssistantMessage m) {
        if (AssistantMessage.ROLE_USER.equals(m.getRole())) {
            return m.getContent();
        }
        AssistantActions.Parsed parsed = AssistantActions.parse(m.getContent());
        if (parsed.actions().isEmpty()) {
            return parsed.text();
        }
        return parsed.text() + "\n［按鈕：" + parsed.actions().stream()
                .map(a -> a.label()).collect(java.util.stream.Collectors.joining("、")) + "］";
    }

    @Transactional(readOnly = true)
    public AssistantUsageView usage() {
        LocalDate today = LocalDate.now();
        return new AssistantUsageView(settings.isEnabled(),
                repository.sumCostSince(today.withDayOfMonth(1).atStartOfDay()),
                settings.getMonthlyBudgetUsd(),
                repository.countQuestionsSince(today.atStartOfDay()),
                repository.countQuestionsSince(today.withDayOfMonth(1).atStartOfDay()),
                usdToTwd);
    }
}
