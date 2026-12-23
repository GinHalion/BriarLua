package com.briarlua;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.util.Log;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.androlua.LuaApplication;
import com.androlua.util.FileUtil;
import com.briarlua.databinding.ActivityErrorBinding;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ErrorActivity extends AppCompatActivity {

    
    public static final String EXTRA_PREVIEW = "EXTRA_PREVIEW";

    private SpannableStringBuilder errorInformation;
    private ActivityErrorBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(com.briarlua.R.style.Theme_Material3_Blue_NoActionBar);
        super.onCreate(savedInstanceState);

        binding = ActivityErrorBinding.inflate(getLayoutInflater());

        Date currentDate = new Date();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        String crashDir = LuaApplication.getInstance().getLuaExtDir("crash");

        String fileName = "crash_" + dateFormat.format(currentDate)
                .replace(" ", "_")
                .replace(":", "_")
                .replace("-", "_") + ".txt";
        File file = new File(crashDir, fileName);

        FileUtil.createDirectory(crashDir);

        
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(true);
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(),
                (v, windowInsets) -> {
                    applyBars(windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()));
                    return WindowInsetsCompat.CONSUMED;
                });

        setContentView(binding.getRoot());
        setSupportActionBar(binding.toolbar);
        setTitle("应用崩溃了");

        boolean preview = getIntent().getBooleanExtra(EXTRA_PREVIEW, false);

        
        
        if (!preview) {
            CrashManager.adoptNativeCrashLog(getIntent());
        }

        SpannableStringBuilder crashDetails =
                CrashManager.getAllErrorDetailsFromIntent(this, getIntent());
        errorInformation = crashDetails;
        if (!preview) {
            try {
                FileUtil.write(file.toString(), crashDetails.toString());
            } catch (java.io.IOException e) {
                Log.w("BriarLua", "crash report save failed", e);
            }
        }

        binding.emessage.setText(crashDetails, TextView.BufferType.SPANNABLE);

        binding.errfab.setOnClickListener(v -> {
            copy(this, crashDetails.toString());
            Toast.makeText(this, "已复制崩溃报告", Toast.LENGTH_SHORT).show();
        });
    }

    
    private void applyBars(Insets bars) {
        if (binding == null) return;
        ViewGroup.MarginLayoutParams abLp =
                (ViewGroup.MarginLayoutParams) binding.appBarLayout.getLayoutParams();
        if (abLp.topMargin != bars.top) {
            abLp.topMargin = bars.top;
            binding.appBarLayout.setLayoutParams(abLp);
        }
        ViewGroup.MarginLayoutParams fabLp =
                (ViewGroup.MarginLayoutParams) binding.errfab.getLayoutParams();
        int margin = dp(16);
        if (fabLp.bottomMargin != margin + bars.bottom
                || fabLp.rightMargin != margin + bars.right) {
            fabLp.bottomMargin = margin + bars.bottom;
            fabLp.rightMargin = margin + bars.right;
            binding.errfab.setLayoutParams(fabLp);
        }
        if (binding.errorScroll.getPaddingBottom() != bars.bottom) {
            binding.errorScroll.setPadding(0, 0, 0, bars.bottom);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void copy(Context context, String text) {
        ClipboardManager clipboard =
                (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        ClipData clip = ClipData.newPlainText("crash_log", text);
        clipboard.setPrimaryClip(clip);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding = null;
    }
}
