package com.magiii.televipnext.design.uikit;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog.ChatType;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog.DialogInfo;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TelegramChannelClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Reusable searchable Telegram chat multi-select sub-page for {@link UiBottomSheet}.
 * <p>
 * Shared by Message Filters ({@link FilterScopePicker}), Deleted Messages Excluded Chats
 * ({@link DeletedMessagesSheet}), and any future per-chat setting. Supports pinning selected
 * chats at the top, category filter pills, live search, and direct {@code @username}/ID lookup.
 */
public final class UiChatPickerPage {

    private static final int MAX_VISIBLE_ROWS = 100;

    private static final ChatType[] CATEGORY_FILTERS = {
            null, // All chats
            ChatType.CHANNEL,
            ChatType.GROUP,
            ChatType.PRIVATE
    };

    /**
     * Bridges the picker UI to any backing storage (in-memory {@link Map}, preferences, DB, etc.).
     */
    public interface SelectionAdapter {
        Map<Long, String> getSelectedSnapshot();

        boolean isSelected(long dialogId);

        void setSelected(long dialogId, String title, boolean selected);

        default int getSelectedCount() {
            Map<Long, String> snap = getSelectedSnapshot();
            return snap != null ? snap.size() : 0;
        }
    }

    /**
     * Convenience {@link SelectionAdapter} backed directly by a mutable {@link Map}.
     */
    public static SelectionAdapter forMap(final Map<Long, String> backingMap) {
        return new SelectionAdapter() {
            @Override
            public Map<Long, String> getSelectedSnapshot() {
                return backingMap != null ? new LinkedHashMap<>(backingMap) : new LinkedHashMap<>();
            }

            @Override
            public boolean isSelected(long dialogId) {
                return backingMap != null && backingMap.containsKey(dialogId);
            }

            @Override
            public int getSelectedCount() {
                return backingMap != null ? backingMap.size() : 0;
            }

            @Override
            public void setSelected(long dialogId, String title, boolean selected) {
                if (backingMap == null || dialogId == 0L) return;
                if (selected) {
                    String clean = title != null && !title.trim().isEmpty() ? title.trim() : ("Chat " + dialogId);
                    backingMap.put(dialogId, clean);
                } else {
                    backingMap.remove(dialogId);
                }
            }
        };
    }

    /**
     * Pushes a searchable chat multi-select page onto {@code sheet}.
     *
     * @param titleOverride optional page title; falls back to {@link Keys#FilterPickChatsTitle}
     */
    public static void open(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette palette,
            Typeface mediumTf,
            boolean rtl,
            String titleOverride,
            SelectionAdapter adapter,
            Runnable onChanged) {
        if (activity == null || sheet == null || palette == null || adapter == null) return;
        new UiChatPickerPage(activity, sheet, palette, mediumTf, rtl, titleOverride, adapter, onChanged).show();
    }

    private final Activity activity;
    private final UiBottomSheet sheet;
    private final UiDesign.Palette p;
    private final Typeface mediumTf;
    private final boolean rtl;
    private final String title;
    private final SelectionAdapter adapter;
    private final Runnable onChanged;
    private final List<DialogInfo> allDialogs = new ArrayList<>();
    private final List<Runnable> visibleRowCheckSyncs = new ArrayList<>();

    private EditText searchEt;
    private TextView clearBtn;
    private final TextView[] filterChips = new TextView[CATEGORY_FILTERS.length];
    private LinearLayout directCard;
    private LinearLayout listCard;
    private TextView doneBtn;

    private ChatType activeFilter = null;
    private TelegramChannelClient.Handle activeResolve;
    private Runnable debouncedSearchRender;
    private boolean closed;

    private UiChatPickerPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette palette,
            Typeface mediumTf,
            boolean rtl,
            String titleOverride,
            SelectionAdapter adapter,
            Runnable onChanged) {
        this.activity = activity;
        this.sheet = sheet;
        this.p = palette;
        this.mediumTf = mediumTf;
        this.rtl = rtl;
        this.title = !TextUtils.isEmpty(titleOverride) ? titleOverride : Translator.get(Keys.FilterPickChatsTitle);
        this.adapter = adapter;
        this.onChanged = onChanged;
    }

    private void show() {
        LinearLayout page = sheet.pushPage(title, this::cleanup);
        if (page == null) return;

        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { cleanup(); }
        });

        loadInitialDialogs();

        page.addView(buildSearchCard(), UiSheetComponents.matchWrap());

        directCard = UiSheetComponents.createCard(activity, p);
        directCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams dcLp = UiSheetComponents.matchWrap();
        dcLp.topMargin = AndroidHelpers.dp(activity, 10);
        page.addView(directCard, dcLp);

        listCard = UiSheetComponents.createCard(activity, p);
        LinearLayout.LayoutParams lcLp = UiSheetComponents.matchWrap();
        lcLp.topMargin = AndroidHelpers.dp(activity, 10);
        page.addView(listCard, lcLp);

        doneBtn = buildDoneButton();
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 44));
        doneLp.topMargin = AndroidHelpers.dp(activity, 12);
        page.addView(doneBtn, doneLp);

        renderList();
    }

    private void loadInitialDialogs() {
        Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(UserConfig.getSelectedAccount());
        LinkedHashMap<Long, DialogInfo> catalog = new LinkedHashMap<>();
        for (DialogInfo d : LocalDialogCatalog.listDialogs()) {
            if (d != null && d.dialogId != 0L && !concealed.contains(d.dialogId)) {
                catalog.put(d.dialogId, d);
            }
        }
        Map<Long, String> initialSelected = adapter.getSelectedSnapshot();
        if (initialSelected != null) {
            for (Map.Entry<Long, String> sel : initialSelected.entrySet()) {
                if (sel.getKey() == null || sel.getKey() == 0L) continue;
                long did = sel.getKey();
                if (concealed.contains(did)) continue;
                DialogInfo existing = catalog.remove(did);
                if (existing != null) {
                    allDialogs.add(existing);
                } else {
                    allDialogs.add(new DialogInfo(
                            did,
                            resolveChatDisplayName(did, sel.getValue()),
                            LocalDialogCatalog.resolvePeerUsername(did),
                            LocalDialogCatalog.inferChatType(did)));
                }
            }
        }
        allDialogs.addAll(catalog.values());
    }

    private LinearLayout buildSearchCard() {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10));

        searchEt = new EditText(activity);
        searchEt.setHint(Translator.get(Keys.FilterPickChatsSearch));
        searchEt.setTextColor(p.textPrimary);
        searchEt.setHintTextColor(p.textMuted);
        searchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        searchEt.setBackground(null);
        searchEt.setSingleLine(true);
        searchEt.setGravity(Gravity.CENTER_VERTICAL | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        searchEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        searchEt.setMinimumHeight(AndroidHelpers.dp(activity, 40));
        searchEt.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 6), AndroidHelpers.dp(activity, 8));
        this.debouncedSearchRender = () -> {
            if (!closed) {
                renderList();
            }
        };
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchEt.removeCallbacks(debouncedSearchRender);
                if (s == null || s.length() == 0) {
                    renderList();
                } else {
                    searchEt.postDelayed(debouncedSearchRender, 130L);
                }
            }
        });

        clearBtn = new TextView(activity);
        clearBtn.setText("\u00D7");
        clearBtn.setTextColor(p.textMuted);
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setVisibility(View.GONE);
        clearBtn.setOnClickListener(v -> searchEt.setText(""));

        LinearLayout searchPill = new LinearLayout(activity);
        searchPill.setOrientation(LinearLayout.HORIZONTAL);
        searchPill.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setBackground(UiDesign.createPillDrawable(p, AndroidHelpers.dp(activity, 12f)));

        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 40), AndroidHelpers.dp(activity, 40));
        if (rtl) {
            searchPill.addView(clearBtn, clrLp);
            searchPill.addView(searchEt, etLp);
        } else {
            searchPill.addView(searchEt, etLp);
            searchPill.addView(clearBtn, clrLp);
        }
        card.addView(searchPill, UiSheetComponents.matchWrap());

        String[] labels = {
                Translator.get(Keys.FilterScopeAllChats),
                Translator.get(Keys.FilterScopeChannels),
                Translator.get(Keys.FilterScopeGroups),
                Translator.get(Keys.FilterScopePrivate)
        };
        UiWrapFlowLayout filterGroup = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        for (int i = 0; i < CATEGORY_FILTERS.length; i++) {
            final ChatType filterVal = CATEGORY_FILTERS[i];
            TextView chip = buildToggleChip(activity, p, mediumTf, labels[i]);
            chip.setOnClickListener(v -> {
                activeFilter = filterVal;
                renderList();
            });
            filterChips[i] = chip;
            filterGroup.addView(chip);
        }
        LinearLayout.LayoutParams fgLp = UiSheetComponents.matchWrap();
        fgLp.topMargin = AndroidHelpers.dp(activity, 9);
        card.addView(filterGroup, fgLp);
        return card;
    }

    private TextView buildDoneButton() {
        float btnRadius = AndroidHelpers.dp(activity, p.usesFloatingChrome ? 13f : 10f);
        int onAccent = p.tokens.onAccentText;
        TextView btn = new TextView(activity);
        btn.setTextColor(onAccent);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, btnRadius));
        btn.setForeground(UiDesign.createPillRippleOverlay(ContrastGuard.withAlpha(onAccent, 46), btnRadius));
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> sheet.popPage());
        return btn;
    }

    private void syncDoneLabel() {
        String base = Translator.get(Keys.Done);
        Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(UserConfig.getSelectedAccount());
        int count;
        if (concealed.isEmpty()) {
            count = adapter.getSelectedCount();
        } else {
            Map<Long, String> snap = adapter.getSelectedSnapshot();
            count = 0;
            if (snap != null) {
                for (Long did : snap.keySet()) {
                    if (did != null && !concealed.contains(did)) {
                        count++;
                    }
                }
            }
        }
        doneBtn.setText(count > 0 ? (base + " (" + count + ")") : base);
    }

    private void renderList() {
        syncDoneLabel();
        for (int i = 0; i < CATEGORY_FILTERS.length; i++) {
            styleToggleChip(activity, p, filterChips[i], activeFilter == CATEGORY_FILTERS[i]);
        }

        String rawQuery = searchEt.getText() != null ? searchEt.getText().toString().trim() : "";
        String lowerQuery = rawQuery.toLowerCase(Locale.ROOT);
        clearBtn.setVisibility(rawQuery.isEmpty() ? View.GONE : View.VISIBLE);

        renderDirectLookup(rawQuery);

        listCard.removeAllViews();
        visibleRowCheckSyncs.clear();
        int shown = 0;
        for (DialogInfo d : allDialogs) {
            if (activeFilter != null && d.type != activeFilter) continue;
            if (!matchesQuery(d, lowerQuery)) continue;
            if (shown > 0) {
                listCard.addView(UiSheetComponents.createDivider(activity, p));
            }
            listCard.addView(buildDialogRow(d));
            if (++shown >= MAX_VISIBLE_ROWS) break;
        }

        if (shown == 0) {
            TextView emptyTv = new TextView(activity);
            emptyTv.setText(Translator.get(Keys.FilterPickChatsEmpty));
            emptyTv.setTextColor(p.textSecondary);
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            emptyTv.setGravity(Gravity.CENTER);
            emptyTv.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 20), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 20));
            listCard.addView(emptyTv, UiSheetComponents.matchWrap());
        }
    }

    private static boolean matchesQuery(DialogInfo d, String lowerQuery) {
        if (lowerQuery.isEmpty()) return true;
        if (d.title != null && d.title.toLowerCase(Locale.ROOT).contains(lowerQuery)) return true;
        if (d.username != null && ("@" + d.username).toLowerCase(Locale.ROOT).contains(lowerQuery)) return true;
        return String.valueOf(d.dialogId).contains(lowerQuery);
    }

    private void renderDirectLookup(String rawQuery) {
        if (activeResolve != null) {
            activeResolve.cancel();
            activeResolve = null;
        }
        directCard.removeAllViews();
        directCard.setVisibility(View.GONE);
        if (rawQuery.isEmpty()) return;

        final Long parsedId = LocalDialogCatalog.parseManualDialogId(rawQuery);
        final String normUn = parsedId == null ? TelegramChannelClient.normalizeUsername(rawQuery) : null;
        if (parsedId == null && (normUn == null || (!rawQuery.startsWith("@") && !rawQuery.contains("t.me/")))) {
            return;
        }
        for (DialogInfo d : allDialogs) {
            if (parsedId != null && d.dialogId == parsedId) return;
            if (normUn != null && d.username != null && d.username.equalsIgnoreCase(normUn)) return;
        }

        String displayTarget = parsedId != null ? ("ID " + parsedId) : ("@" + normUn);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 11), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView addTv = new TextView(activity);
        addTv.setText("+ " + String.format(Locale.getDefault(),
                Translator.get(Keys.FilterPickChatsAddDirect), displayTarget));
        addTv.setTextColor(p.tokens.accentText);
        addTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        addTv.setTypeface(mediumTf);
        addTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        addTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        row.addView(addTv, UiSheetComponents.matchWrap());

        TextView statusTv = new TextView(activity);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        statusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        statusTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams stLp = UiSheetComponents.matchWrap();
        stLp.topMargin = AndroidHelpers.dp(activity, 4);
        row.addView(statusTv, stLp);

        row.setOnClickListener(v -> handleDirectAdd(parsedId, normUn, row, statusTv));
        directCard.addView(row, UiSheetComponents.matchWrap());
        directCard.setVisibility(View.VISIBLE);
    }

    private void handleDirectAdd(Long parsedId, String normUn, LinearLayout row, TextView statusTv) {
        AndroidHelpers.hideKeyboard(activity, searchEt);
        int account = UserConfig.getSelectedAccount();
        if (parsedId != null) {
            if (HiddenChatsSession.shouldConcealDialog(account, parsedId)) {
                statusTv.setTextColor(p.tokens.dangerRed);
                statusTv.setText(Translator.get(Keys.FilterPickChatsEmpty));
                statusTv.setVisibility(View.VISIBLE);
                return;
            }
            commitDirectSelection(new DialogInfo(
                    parsedId,
                    resolveChatDisplayName(parsedId, null),
                    LocalDialogCatalog.resolvePeerUsername(parsedId),
                    LocalDialogCatalog.inferChatType(parsedId)));
            return;
        }
        DialogInfo local = LocalDialogCatalog.resolveDialogByUsername(normUn);
        if (local != null && local.dialogId != 0L) {
            if (HiddenChatsSession.shouldConcealDialog(account, local.dialogId)) {
                statusTv.setTextColor(p.tokens.dangerRed);
                statusTv.setText(Translator.get(Keys.FilterPickChatsEmpty));
                statusTv.setVisibility(View.VISIBLE);
                return;
            }
            commitDirectSelection(local);
            return;
        }

        statusTv.setTextColor(p.tokens.accentText);
        statusTv.setText(Translator.get(Keys.FilterShadowBanResolving));
        statusTv.setVisibility(View.VISIBLE);
        row.setEnabled(false);

        if (activeResolve != null) activeResolve.cancel();
        activeResolve = TelegramChannelClient.resolveChannel(normUn, false, ch -> {
            activeResolve = null;
            if (closed || !sheet.dialog.isShowing()) return;
            if (ch != null && ch.channelId > 0L) {
                row.setEnabled(true);
                long did = -ch.channelId;
                if (HiddenChatsSession.shouldConcealDialog(account, did)) {
                    statusTv.setTextColor(p.tokens.dangerRed);
                    statusTv.setText(Translator.get(Keys.FilterShadowBanNotFound));
                    statusTv.setVisibility(View.VISIBLE);
                    return;
                }
                commitDirectSelection(new DialogInfo(
                        did,
                        resolveChatDisplayName(did, "@" + ch.username),
                        ch.username,
                        LocalDialogCatalog.inferChatType(did)));
                return;
            }
            activeResolve = TelegramChannelClient.resolveUser(
                    account,
                    normUn, false, user -> {
                        activeResolve = null;
                        if (closed || !sheet.dialog.isShowing()) return;
                        row.setEnabled(true);
                        if (user != null && user.userId > 0L) {
                            long did = user.userId;
                            if (HiddenChatsSession.shouldConcealDialog(account, did)) {
                                statusTv.setTextColor(p.tokens.dangerRed);
                                statusTv.setText(Translator.get(Keys.FilterShadowBanNotFound));
                                statusTv.setVisibility(View.VISIBLE);
                                return;
                            }
                            commitDirectSelection(new DialogInfo(
                                    did,
                                    resolveChatDisplayName(did, "@" + user.username),
                                    user.username,
                                    LocalDialogCatalog.ChatType.PRIVATE));
                        } else {
                            statusTv.setTextColor(p.tokens.dangerRed);
                            statusTv.setText(Translator.get(Keys.FilterShadowBanNotFound));
                            statusTv.setVisibility(View.VISIBLE);
                        }
                    });
        });
    }

    private void commitDirectSelection(DialogInfo info) {
        adapter.setSelected(info.dialogId, info.title, true);
        allDialogs.removeIf(d -> d.dialogId == info.dialogId);
        allDialogs.add(0, info);
        if (onChanged != null) onChanged.run();
        if (searchEt.getText() != null && searchEt.getText().length() > 0) {
            searchEt.setText("");
        } else {
            renderList();
        }
    }

    private View buildDialogRow(final DialogInfo info) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 54));
        row.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 9), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 9));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(activity);
        titleTv.setText(info.title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        String typeLabel = chatTypeLabel(info.type);
        String subText = !TextUtils.isEmpty(info.username)
                ? (typeLabel + " \u00B7 @" + info.username)
                : typeLabel;
        TextView subTv = new TextView(activity);
        subTv.setText(subText);
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = UiSheetComponents.matchWrap();
        subLp.topMargin = AndroidHelpers.dp(activity, 2);

        textCol.addView(titleTv, UiSheetComponents.matchWrap());
        textCol.addView(subTv, subLp);

        final TextView checkView = new TextView(activity);
        checkView.setGravity(Gravity.CENTER);
        checkView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        checkView.setTypeface(mediumTf);

        final GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        checkView.setBackground(circle);
        final Boolean[] lastChecked = new Boolean[1];
        final int strokeWidthPx = AndroidHelpers.dp(activity, 1.5f);

        final Runnable syncCheck = () -> {
            boolean checked = adapter.isSelected(info.dialogId);
            if (lastChecked[0] != null && lastChecked[0] == checked) {
                return;
            }
            lastChecked[0] = checked;
            if (checked) {
                circle.setColor(p.accentBlue);
                circle.setStroke(0, Color.TRANSPARENT);
                checkView.setText("\u2713");
                checkView.setTextColor(p.tokens.onAccentText);
            } else {
                circle.setColor(Color.TRANSPARENT);
                circle.setStroke(strokeWidthPx, p.textMuted);
                checkView.setText("");
            }
        };
        visibleRowCheckSyncs.add(syncCheck);
        syncCheck.run();

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 24), AndroidHelpers.dp(activity, 24));
        if (rtl) {
            ckLp.rightMargin = AndroidHelpers.dp(activity, 12);
            row.addView(checkView, ckLp);
            row.addView(textCol, tcLp);
        } else {
            tcLp.rightMargin = AndroidHelpers.dp(activity, 12);
            row.addView(textCol, tcLp);
            row.addView(checkView, ckLp);
        }

        row.setOnClickListener(v -> {
            adapter.setSelected(info.dialogId, info.title, !adapter.isSelected(info.dialogId));
            for (Runnable r : visibleRowCheckSyncs) {
                r.run();
            }
            syncDoneLabel();
            if (onChanged != null) onChanged.run();
        });
        return row;
    }

    private void cleanup() {
        closed = true;
        if (searchEt != null && debouncedSearchRender != null) {
            searchEt.removeCallbacks(debouncedSearchRender);
        }
        AndroidHelpers.hideKeyboard(activity, searchEt);
        if (activeResolve != null) {
            activeResolve.cancel();
            activeResolve = null;
        }
    }

    // -------------------------------------------------------------------------
    // Shared UI Helpers
    // -------------------------------------------------------------------------

    public static String resolveChatDisplayName(long dialogId, String fallbackTitle) {
        if (fallbackTitle != null && !fallbackTitle.trim().isEmpty()) {
            return fallbackTitle.trim();
        }
        String live = LocalDialogCatalog.resolvePeerTitle(dialogId);
        if (live != null && !live.trim().isEmpty()) {
            return live.trim();
        }
        return "Chat " + dialogId;
    }

    static TextView buildToggleChip(Context ctx, UiDesign.Palette p, Typeface tf, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(tf);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setMinimumHeight(AndroidHelpers.dp(ctx, 40));
        tv.setPadding(AndroidHelpers.dp(ctx, 13), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 13), AndroidHelpers.dp(ctx, 8));
        tv.setBackground(new GradientDrawable());
        tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(ctx, 13)));
        tv.setClipToOutline(true);
        UiDesign.attachPressScale(tv);
        return tv;
    }

    static void styleToggleChip(Context ctx, UiDesign.Palette p, TextView chip, boolean active) {
        GradientDrawable bg = (GradientDrawable) chip.getBackground();
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 13));
        bg.setColor(active ? p.accentSoft : p.divider);
        bg.setStroke(
                active ? Math.max(1, AndroidHelpers.dp(ctx, 0.8f)) : 0,
                active ? Color.argb(95, Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)) : Color.TRANSPARENT);
        chip.setTextColor(active ? p.tokens.accentText : p.textSecondary);
    }

    private static String chatTypeLabel(ChatType type) {
        if (type == ChatType.CHANNEL) return Translator.get(Keys.FilterScopeChannels);
        if (type == ChatType.PRIVATE) return Translator.get(Keys.FilterScopePrivate);
        return Translator.get(Keys.FilterScopeGroups);
    }

}
