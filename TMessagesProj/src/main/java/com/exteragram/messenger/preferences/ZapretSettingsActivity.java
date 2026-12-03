package com.exteragram.messenger.preferences;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.exteragram.zapret.ZapretManager;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.ShadowSectionCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

public class ZapretSettingsActivity extends BaseFragment {

    private RecyclerListView listView;
    private ListAdapter adapter;

    private int rowCount;
    private int enableRow;
    private int divider1Row;
    private int headerRow;
    private int autoSelectRow;
    private int presetsRow;
    private int customArgsRow;
    private int restartRow;
    private int infoRow;

    private boolean isTesting = false;
    private int testProgress = 0;

    @Override
    public boolean onFragmentCreate() {
        updateRows();
        return super.onFragmentCreate();
    }

    private void updateRows() {
        rowCount = 0;
        enableRow = rowCount++;
        divider1Row = rowCount++;
        headerRow = rowCount++;
        autoSelectRow = rowCount++;
        presetsRow = rowCount++;
        customArgsRow = rowCount++;
        restartRow = rowCount++;
        infoRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("Обход блокировок (Zapret)");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        fragmentView = new FrameLayout(context);
        FrameLayout frameLayout = (FrameLayout) fragmentView;
        frameLayout.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setVerticalScrollBarEnabled(false);
        listView.setAdapter(adapter = new ListAdapter(context));
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((view, position) -> {
            if (position == enableRow) {
                boolean next = !ZapretManager.isEnabled();
                ZapretManager.setEnabled(next);
                if (view instanceof TextCheckCell) {
                    ((TextCheckCell) view).setChecked(next);
                }
            } else if (position == autoSelectRow) {
                if (isTesting) return;
                startAutoSelect();
            } else if (position == presetsRow) {
                showPresetsDialog(context);
            } else if (position == customArgsRow) {
                showCustomArgsDialog(context);
            } else if (position == restartRow) {
                new Thread(ZapretManager::restart).start();
                if (getParentActivity() != null) {
                    AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
                    b.setTitle("Zapret");
                    b.setMessage("Локальные прокси перезапущены (TG WS :1082 + ByeDPI :1080).");
                    b.setPositiveButton("OK", null);
                    showDialog(b.create());
                }
            }
        });

        return fragmentView;
    }

    private void startAutoSelect() {
        isTesting = true;
        testProgress = 0;
        if (adapter != null) adapter.notifyItemChanged(autoSelectRow);

        new Thread(() -> {
            int best = ZapretManager.autoSelectBestStrategy(() -> {
                testProgress++;
                AndroidUtilities.runOnUIThread(() -> {
                    if (adapter != null) adapter.notifyItemChanged(autoSelectRow);
                });
            });
            AndroidUtilities.runOnUIThread(() -> {
                isTesting = false;
                if (adapter != null) {
                    adapter.notifyItemChanged(autoSelectRow);
                    adapter.notifyItemChanged(customArgsRow);
                }
                if (getParentActivity() != null) {
                    AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
                    b.setTitle("Подбор завершён");
                    b.setMessage("Выбрана стратегия #" + (best + 1) + ":\n" + ZapretManager.getCurrentArgs());
                    b.setPositiveButton("Отлично", null);
                    showDialog(b.create());
                }
            });
        }).start();
    }

    private void showPresetsDialog(Context context) {
        if (getParentActivity() == null) return;
        String[] items = new String[ZapretManager.PRESETS.length];
        for (int i = 0; i < ZapretManager.PRESETS.length; i++) {
            items[i] = "Стратегия #" + (i + 1) + ": " + ZapretManager.PRESETS[i];
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Готовые стратегии DPI");
        builder.setItems(items, (dialog, which) -> {
            ZapretManager.setCustomArgs(ZapretManager.PRESETS[which]);
            if (adapter != null) adapter.notifyItemChanged(customArgsRow);
        });
        showDialog(builder.create());
    }

    private void showCustomArgsDialog(Context context) {
        if (getParentActivity() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Аргументы ByeDPI");

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(8), AndroidUtilities.dp(24), AndroidUtilities.dp(8));

        final EditTextBoldCursor editText = new EditTextBoldCursor(context);
        editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        editText.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        editText.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        editText.setHint("--split 1 --disorder 1 ...");
        editText.setText(ZapretManager.getCurrentArgs());
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editText.setMinLines(2);
        editText.setMaxLines(5);
        editText.setGravity(Gravity.START | Gravity.TOP);
        container.addView(editText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        builder.setView(container);
        builder.setPositiveButton("Сохранить", (dialog, which) -> {
            ZapretManager.setCustomArgs(editText.getText().toString());
            if (adapter != null) adapter.notifyItemChanged(customArgsRow);
        });
        builder.setNegativeButton(LocaleController.getString("Cancel", R.string.Cancel), null);
        showDialog(builder.create());
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        public ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int pos = holder.getAdapterPosition();
            return pos == enableRow || pos == autoSelectRow || pos == presetsRow || pos == customArgsRow || pos == restartRow;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == enableRow) return 1;
            if (position == divider1Row) return 2;
            if (position == headerRow) return 3;
            if (position == infoRow) return 4;
            return 0;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case 1:
                    view = new TextCheckCell(mContext);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case 2:
                    view = new ShadowSectionCell(mContext);
                    break;
                case 3:
                    view = new HeaderCell(mContext);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case 4:
                    view = new TextInfoPrivacyCell(mContext);
                    break;
                default:
                    view = new TextSettingsCell(mContext);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
            }
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            switch (holder.getItemViewType()) {
                case 0: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    if (position == autoSelectRow) {
                        String val = isTesting ? (testProgress + "/" + ZapretManager.PRESETS.length) : "Запустить";
                        cell.setTextAndValue("Автоподбор стратегии", val, true);
                    } else if (position == presetsRow) {
                        cell.setTextAndValue("Выбрать из списка", ZapretManager.PRESETS.length + " пресетов", true);
                    } else if (position == customArgsRow) {
                        cell.setTextAndValue("Свои аргументы DPI", ZapretManager.getCurrentArgs(), true);
                    } else if (position == restartRow) {
                        cell.setText("Перезапустить прокси", false);
                    }
                    break;
                }
                case 1: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    cell.setTextAndCheck("Встроенный обход DPI и TG WS", ZapretManager.isEnabled(), false);
                    break;
                }
                case 3: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    cell.setText("Настройка стратегий (YouTube + TG)");
                    break;
                }
                case 4: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    cell.setText("TG WS Proxy работает на 127.0.0.1:1082 для ускорения Telegram. ByeDPI работает на 127.0.0.1:1080 для загрузки превью YouTube.");
                    break;
                }
            }
        }
    }
} 
