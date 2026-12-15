package com.eb210.rfinal;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/**
 * 錯字本：列出使用者在單詞練習裡念錯過的字/音（聲母、韻母、聲調皆算）。
 * 同一個字的不同錯法(例如某次聲母錯、某次聲調錯)合併顯示成一行；支援依次數/時間/注音
 * 順序排序；每一行可以左滑刪除，也可以一鍵清空全部紀錄。
 *
 * 點一行會進入 PronunciationTunerActivity 練習那個字；ㄅㄆㄇ 以外的音目前後端還沒有評分
 * 能力，點進去會看到「開發中」的提示，而不是真的能錄音評分。
 */
public class MistakeListActivity extends BaseActivity {

    private PronunciationMistakeDbHelper mistakeDbHelper;
    private RecyclerView recyclerView;
    private TextView tvEmpty;
    private Button btnSort;
    private MistakeAdapter adapter;
    private final List<PronunciationMistakeDbHelper.CharacterMistakeGroup> currentGroups = new ArrayList<>();
    private PronunciationMistakeDbHelper.SortMode sortMode = PronunciationMistakeDbHelper.SortMode.BY_COUNT;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mistake_list);
        FeatureGuide.attach(this, "mistakes");

        mistakeDbHelper = new PronunciationMistakeDbHelper(this);

        recyclerView = findViewById(R.id.rvMistakes);
        tvEmpty = findViewById(R.id.tvMistakeListEmpty);
        btnSort = findViewById(R.id.btnSort);

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MistakeAdapter();
        recyclerView.setAdapter(adapter);

        new ItemTouchHelper(new SwipeToDeleteCallback()).attachToRecyclerView(recyclerView);

        btnSort.setOnClickListener(v -> showSortMenu());

        Button btnClearAll = findViewById(R.id.btnClearAll);
        btnClearAll.setOnClickListener(v -> confirmClearAll());

        Button btnBack = findViewById(R.id.btnBackFromMistakeList);
        btnBack.setOnClickListener(v -> finish());

        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 從調音器練習完回來時，紀錄可能沒變(調音器目前只負責錄音評分，不會新增/刪除
        // 錯字本資料)，但重新整理一次也無妨，確保畫面跟資料庫一致。
        reload();
    }

    private void reload() {
        currentGroups.clear();
        currentGroups.addAll(mistakeDbHelper.getMistakeGroups(sortMode));
        if (currentGroups.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            showListControls(false);
            tvEmpty.setVisibility(View.VISIBLE);
        } else {
            recyclerView.setVisibility(View.VISIBLE);
            showListControls(true);
            tvEmpty.setVisibility(View.GONE);
        }
        adapter.notifyDataSetChanged();
    }

    /** 沒有紀錄時，排序與「一鍵全部刪除」都用不到，藏起來只留說明與返回。 */
    private void showListControls(boolean show) {
        btnSort.setVisibility(show ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnClearAll).setVisibility(show ? View.VISIBLE : View.GONE);
        View go = findViewById(R.id.btnGoWordPractice);
        go.setVisibility(show ? View.GONE : View.VISIBLE);
        go.setOnClickListener(v -> {
            startActivity(MainActivitya.chineseWords(this));
            finish();
        });
    }

    private void showSortMenu() {
        PopupMenu popup = new PopupMenu(this, btnSort);
        popup.getMenu().add(0, 0, 0, "依錯誤次數排序");
        popup.getMenu().add(0, 1, 1, "依錯誤時間排序");
        popup.getMenu().add(0, 2, 2, "依注音順序排序（ㄅㄆㄇ...）");
        popup.getMenu().add(0, 3, 3, "依聲調\uDB40\uDDE1排序");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0:
                    sortMode = PronunciationMistakeDbHelper.SortMode.BY_COUNT;
                    btnSort.setText("排序：次數 ▾");
                    break;
                case 1:
                    sortMode = PronunciationMistakeDbHelper.SortMode.BY_TIME;
                    btnSort.setText("排序：時間 ▾");
                    break;
                case 2:
                    sortMode = PronunciationMistakeDbHelper.SortMode.BY_BOPOMOFO_ORDER;
                    btnSort.setText("排序：注音 ▾");
                    break;
                case 3:
                    sortMode = PronunciationMistakeDbHelper.SortMode.BY_TONE;
                    btnSort.setText("排序：聲調\uDB40\uDDE1 ▾");
                    break;
                default:
                    break;
            }
            reload();
            return true;
        });
        popup.show();
    }

    private void confirmClearAll() {
        if (currentGroups.isEmpty()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("清空錯題")
                .setMessage("確定要刪除全部常錯字紀錄嗎？這個動作沒辦法復原。")
                .setPositiveButton("刪除", (dialog, which) -> {
                    mistakeDbHelper.deleteAllMistakes();
                    reload();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void deleteGroup(int position) {
        if (position < 0 || position >= currentGroups.size()) {
            return;
        }
        PronunciationMistakeDbHelper.CharacterMistakeGroup group = currentGroups.get(position);
        mistakeDbHelper.deleteMistakesForCharacter(group.character);
        currentGroups.remove(position);
        adapter.notifyItemRemoved(position);
        if (currentGroups.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            showListControls(false);
            tvEmpty.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mistakeDbHelper != null) {
            mistakeDbHelper.close();
            mistakeDbHelper = null;
        }
    }

    /** 把一組 PhonemeCount 組成「錯在：ㄅ、ˋ（3、5次）」這樣的顯示文字。 */
    private static String formatDetail(PronunciationMistakeDbHelper.CharacterMistakeGroup group) {
        StringBuilder phonemes = new StringBuilder();
        StringBuilder counts = new StringBuilder();
        List<PronunciationMistakeDbHelper.PhonemeCount> list = group.phonemeCounts;
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                phonemes.append("、");
                counts.append("、");
            }
            phonemes.append(list.get(i).phoneme);
            counts.append(list.get(i).count);
        }
        // 注音字型每個字旁還有注音，特大字時較長的一串會把「次）」擠到下一行；
        // 超過兩個符號就讓次數自己一行，斷在固定位置
        String sep = phonemes.length() > 2 ? "\n" : "";
        return "錯在：" + phonemes + sep + "（" + counts + "次）";
    }

    private class MistakeAdapter extends RecyclerView.Adapter<MistakeAdapter.ViewHolder> {

        class ViewHolder extends RecyclerView.ViewHolder {
            final TextView tvChar;
            final TextView tvDetail;

            ViewHolder(View itemView) {
                super(itemView);
                tvChar = itemView.findViewById(R.id.tvItemChar);
                tvDetail = itemView.findViewById(R.id.tvItemDetail);
            }
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.list_item_mistake, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            PronunciationMistakeDbHelper.CharacterMistakeGroup group = currentGroups.get(position);
            holder.tvChar.setText(PolyphoneText.withNeutralZi(MistakeListActivity.this, group.character));
            holder.tvDetail.setText(formatDetail(group));
            holder.itemView.setOnClickListener(v -> {
                // 調音器現在評分整個字(聲母+韻母+聲調)，不是只評分某一個曾經錯過的符號
                Intent intent = new Intent(MistakeListActivity.this, PronunciationTunerActivity.class);
                intent.putExtra(PronunciationTunerActivity.EXTRA_CHARACTER, group.character);
                intent.putExtra(PronunciationTunerActivity.EXTRA_EXPECTED_BOPOMOFO, group.expectedBopomofo);
                startActivity(intent);
            });
        }

        @Override
        public int getItemCount() {
            return currentGroups.size();
        }
    }

    /** 左滑刪除：滑動時畫出紅底垃圾桶圖示，放開後真的刪掉那一筆。 */
    private class SwipeToDeleteCallback extends ItemTouchHelper.SimpleCallback {

        private final Drawable deleteIcon;
        private final int backgroundColor = Color.parseColor("#B00020");

        SwipeToDeleteCallback() {
            super(0, ItemTouchHelper.LEFT);
            deleteIcon = androidx.core.content.ContextCompat.getDrawable(
                    MistakeListActivity.this, android.R.drawable.ic_menu_delete);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder,
                               @NonNull RecyclerView.ViewHolder target) {
            return false;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            deleteGroup(viewHolder.getAdapterPosition());
        }

        @Override
        public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView recyclerView,
                                 @NonNull RecyclerView.ViewHolder viewHolder, float dX, float dY,
                                 int actionState, boolean isCurrentlyActive) {
            View itemView = viewHolder.itemView;
            if (dX < 0) {
                c.save();
                c.clipRect(itemView.getLeft(), itemView.getTop(), itemView.getRight(), itemView.getBottom());
                c.drawColor(backgroundColor);
                if (deleteIcon != null) {
                    int iconMargin = (itemView.getHeight() - deleteIcon.getIntrinsicHeight()) / 2;
                    int iconTop = itemView.getTop() + iconMargin;
                    int iconBottom = iconTop + deleteIcon.getIntrinsicHeight();
                    int iconRight = itemView.getRight() - iconMargin;
                    int iconLeft = iconRight - deleteIcon.getIntrinsicWidth();
                    deleteIcon.setBounds(iconLeft, iconTop, iconRight, iconBottom);
                    deleteIcon.setTint(Color.WHITE);
                    deleteIcon.draw(c);
                }
                c.restore();
            }
            super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
        }
    }
}
