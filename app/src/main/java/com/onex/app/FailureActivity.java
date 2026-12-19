package com.onex.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/** Displays the persisted failures and unexpected Java exceptions captured by OneX. */
public final class FailureActivity extends AppCompatActivity implements FailureLogManager.Listener {
    private View root;
    private RecyclerView recycler;
    private TextView empty;
    private FailureLogAdapter adapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_failures);
        root = findViewById(R.id.failuresRoot);
        recycler = findViewById(R.id.rvFailures);
        empty = findViewById(R.id.tvFailuresEmpty);

        ImageButton back = findViewById(R.id.btnFailuresBack);
        back.setOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());

        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setItemAnimator(null);
        adapter = new FailureLogAdapter(this, this::copyRecord);
        recycler.setAdapter(adapter);
        renderRecords(FailureLogManager.getRecords(this));
    }

    @Override
    protected void onStart() {
        super.onStart();
        FailureLogManager.addListener(this);
    }

    @Override
    protected void onStop() {
        FailureLogManager.removeListener(this);
        super.onStop();
    }

    @Override
    public void onFailureLogChanged(List<FailureLogManager.FailureRecord> records,
                                    FailureLogManager.FailureRecord newest) {
        renderRecords(records);
    }

    private void renderRecords(List<FailureLogManager.FailureRecord> records) {
        if (adapter == null || recycler == null) return;
        adapter.submitItems(records);
        boolean isEmpty = records == null || records.isEmpty();
        empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        recycler.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private void copyRecord(FailureLogManager.FailureRecord record) {
        if (record == null) return;
        String type = getString(FailureLogManager.TYPE_SERVER.equals(record.type)
                ? R.string.failure_type_server : R.string.failure_type_java);
        String date = DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM, DateFormat.MEDIUM).format(new Date(record.occurredAt));
        StringBuilder text = new StringBuilder()
                .append(type).append('\n')
                .append(date).append('\n')
                .append(record.reason);
        if (!record.details.isEmpty()) text.append("\n\n").append(record.details);

        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Snackbar.make(root, R.string.failure_copy_unavailable, Snackbar.LENGTH_LONG).show();
            return;
        }
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText(
                    getString(R.string.failure_copy_label), text.toString()));
            Snackbar.make(root, R.string.failure_copied, Snackbar.LENGTH_SHORT).show();
        } catch (RuntimeException copyFailure) {
            // Clipboard exceptions are diagnostic incidents, not ordinary snackbar feedback.
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Copying a OneX diagnostic entry", copyFailure);
        }
    }
}
