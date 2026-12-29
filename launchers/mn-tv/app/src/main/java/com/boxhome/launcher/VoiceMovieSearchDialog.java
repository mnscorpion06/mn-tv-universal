package com.boxhome.launcher;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Liquid Glass Movie & TV Series Voice Search Dialog (MN TV v4.5):
 * - Movies & TV Series ONLY (App Search completely removed).
 * - Active Voice Search using inline Android SpeechRecognizer + seamless fallback to
 *   Google Voice Search RecognizerIntent for easy multi-accent recognition.
 * - Multi-hypothesis accent fusion + phonetic/fuzzy matching + live Cinemeta movie/series search.
 * - Clicking any result opens the media app DIRECTLY to that movie or TV series page!
 */
final class VoiceMovieSearchDialog {

    interface Callback {
        void onOpenMovieOrSeries(MovieResult hit);
        void onToggleWatchLater(MovieResult hit);
        void onRequestSystemVoiceIntent(Intent recognizerIntent);
        boolean hasRecordAudioPermission();
        void requestRecordAudioPermission();
    }

    static final class MovieResult {
        final String id;           // IMDb tt... id
        final String type;         // "movie" or "series"
        final String title;
        final String year;
        final String subtitle;     // e.g. "Movie • 2014" or "Continue Watching • 24%"
        final String sourceBadge;  // e.g. "Nuvio", "Continue", "Library"
        final String backdropUrl;
        final String posterUrl;
        final String logoUrl;
        final String stremioUri;
        final int season;
        final int episode;
        int matchScore;

        MovieResult(String id, String type, String title, String year, String subtitle,
                    String sourceBadge, String backdropUrl, String posterUrl, String logoUrl,
                    String stremioUri, int season, int episode, int matchScore) {
            this.id = id != null ? id : "";
            this.type = (type != null && !type.isEmpty()) ? type : "movie";
            this.title = title != null ? title : "";
            this.year = year != null ? year : "";
            this.subtitle = subtitle != null ? subtitle : "";
            this.sourceBadge = sourceBadge != null ? sourceBadge : "Nuvio";
            this.backdropUrl = backdropUrl != null ? backdropUrl : "";
            this.posterUrl = posterUrl != null ? posterUrl : "";
            this.logoUrl = logoUrl != null ? logoUrl : "";
            this.stremioUri = stremioUri != null ? stremioUri : "";
            this.season = season;
            this.episode = episode;
            this.matchScore = matchScore;
        }
    }

    private final Activity activity;
    private final int screenW;
    private final int screenH;
    private final NavSoundPlayer navSounds;
    private final List<HighlightsRepository.Highlight> localHighlights;
    private final Callback callback;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final ExecutorService RANDOM_EXEC = Executors.newSingleThreadExecutor();
    private static volatile List<RandomCandidate> cachedRemoteMovies = null;
    private static volatile long cachedRemoteMoviesAt = 0L;
    private static volatile String cachedGenreSig = "";

    private Dialog dialog;
    private EditText searchInput;
    private LinearLayout voiceBtn;
    private ImageView voiceIcon;
    private TextView voiceLabel;
    private TextView randomBtn;
    private TextView accentBtn;
    private TextView closeBtn;
    private TextView statusLabel;
    private LinearLayout hypothesisBar;
    private LinearLayout resultsContainer;
    private ScrollView resultsScroll;

    private SpeechRecognizer speechRecognizer;
    private boolean isListening = false;
    private boolean suppressTextSearch = false;
    private int searchSeq = 0;
    private Runnable pendingDebounce;
    private final List<String> lastHypotheses = new ArrayList<>();
    private final Set<String> seenRandomIds = new HashSet<>();
    private final Random randomRng = new Random();
    private int randomRollCount = 0;
    private boolean remoteMoviesLoading = false;

    private static final class RandomCandidate {
        final String id;
        final String title;
        final String year;
        final String rating;
        final String genres;
        final String description;
        final String backdropUrl;
        final String posterUrl;
        final String logoUrl;
        final String stremioUri;
        final String originTag;

        RandomCandidate(String id, String title, String year, String rating, String genres,
                        String description, String backdropUrl, String posterUrl, String logoUrl,
                        String stremioUri, String originTag) {
            this.id = id != null ? id : "";
            this.title = title != null ? title : "";
            this.year = year != null ? year : "";
            this.rating = rating != null ? rating : "";
            this.genres = genres != null ? genres : "";
            this.description = description != null ? description : "";
            this.backdropUrl = backdropUrl != null ? backdropUrl : "";
            this.posterUrl = posterUrl != null ? posterUrl : "";
            this.logoUrl = logoUrl != null ? logoUrl : "";
            this.stremioUri = stremioUri != null ? stremioUri : "";
            this.originTag = originTag != null ? originTag : "Catalog";
        }
    }

    VoiceMovieSearchDialog(Activity activity, int screenW, int screenH, NavSoundPlayer navSounds,
                           List<HighlightsRepository.Highlight> localHighlights, Callback callback) {
        this.activity = activity;
        this.screenW = screenW;
        this.screenH = screenH;
        this.navSounds = navSounds;
        this.localHighlights = localHighlights != null ? new ArrayList<>(localHighlights) : new ArrayList<>();
        this.callback = callback;
    }

    boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }

    void show() {
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        float rootRadius = screenH * 0.028f;
        FrameLayout outer = new FrameLayout(activity);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        // Real AGSL / Refractive Liquid Glass dialog backdrop
        LiquidGlassView glassBg = new LiquidGlassView(activity, rootRadius, 0xE60B1220);
        glassBg.setSpecStrength(0.90f);
        outer.addView(glassBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        int padX = Math.round(screenW * 0.028f);
        int padY = Math.round(screenH * 0.028f);
        root.setPadding(padX, padY, padX, padY);

        // --- HEADER ROW ---
        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setClipChildren(false);

        TextView titleTv = new TextView(activity);
        titleTv.setText("Search Movies & TV Series");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.029f);
        titleTv.setLetterSpacing(-0.01f);
        headerRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        randomBtn = makeUnifiedPillButton("Random");
        randomBtn.setId(View.generateViewId());
        randomBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            generateRandomMoviePick(false);
        });
        LinearLayout.LayoutParams rndLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rndLp.setMarginEnd(Math.round(screenW * 0.009f));
        headerRow.addView(randomBtn, rndLp);

        accentBtn = makeUnifiedPillButton(formatAccentLabel(LauncherPrefs.getVoiceAccentMode(activity)));
        accentBtn.setId(View.generateViewId());
        accentBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            cycleAccentMode();
        });
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        accLp.setMarginEnd(Math.round(screenW * 0.009f));
        headerRow.addView(accentBtn, accLp);

        closeBtn = makeUnifiedPillButton("Close");
        closeBtn.setId(View.generateViewId());
        closeBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            dismiss();
        });
        headerRow.addView(closeBtn);

        // Explicit consistent D-pad navigation & 3D boundary bounce across the 3 header buttons
        randomBtn.setNextFocusLeftId(randomBtn.getId());
        randomBtn.setNextFocusRightId(accentBtn.getId());
        randomBtn.setNextFocusUpId(randomBtn.getId());
        accentBtn.setNextFocusLeftId(randomBtn.getId());
        accentBtn.setNextFocusRightId(closeBtn.getId());
        accentBtn.setNextFocusUpId(accentBtn.getId());
        closeBtn.setNextFocusLeftId(accentBtn.getId());
        closeBtn.setNextFocusRightId(closeBtn.getId());
        closeBtn.setNextFocusUpId(closeBtn.getId());

        attachPillBoundaryBounce(randomBtn, true, false, true);
        attachPillBoundaryBounce(accentBtn, false, false, true);
        attachPillBoundaryBounce(closeBtn, false, true, true);

        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = Math.round(screenH * 0.018f);
        root.addView(headerRow, hdrLp);

        // --- VOICE + SEARCH INPUT BAR ---
        LinearLayout inputRow = new LinearLayout(activity);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setClipChildren(false);
        inputRow.setClipToPadding(false);

        voiceBtn = new LinearLayout(activity);
        voiceBtn.setOrientation(LinearLayout.HORIZONTAL);
        voiceBtn.setGravity(Gravity.CENTER);
        voiceBtn.setFocusable(true);
        voiceBtn.setFocusableInTouchMode(true);
        voiceBtn.setClickable(true);
        voiceBtn.setSoundEffectsEnabled(false);
        int vPadX = Math.round(screenW * 0.018f);
        int vPadY = Math.round(screenH * 0.014f);
        voiceBtn.setPadding(vPadX, vPadY, vPadX, vPadY);

        int micSz = Math.round(screenH * 0.028f);
        voiceIcon = new ImageView(activity);
        voiceIcon.setImageResource(R.drawable.ic_mic);
        voiceIcon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams miLp = new LinearLayout.LayoutParams(micSz, micSz);
        miLp.setMarginEnd(Math.round(screenW * 0.008f));
        voiceBtn.addView(voiceIcon, miLp);

        voiceLabel = new TextView(activity);
        voiceLabel.setText("Voice Search");
        voiceLabel.setTextColor(Color.WHITE);
        voiceLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        voiceLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0205f);
        voiceBtn.addView(voiceLabel);

        styleVoiceButton(false, false);
        voiceBtn.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            styleVoiceButton(hasFocus, isListening);
            MotionEngine.animateCardFocus(v, hasFocus, 1.06f);
        });
        voiceBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            if (isListening) {
                stopVoiceListening();
            } else {
                startVoiceSearch();
            }
        });

        LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vbLp.setMarginEnd(Math.round(screenW * 0.014f));
        inputRow.addView(voiceBtn, vbLp);

        // Liquid Glass Input Field
        FrameLayout inputWrap = new FrameLayout(activity);
        float inRad = screenH * 0.018f;
        LiquidGlassView inputGlass = new LiquidGlassView(activity, inRad, 0xCC131E33);
        inputGlass.setSpecStrength(0.65f);
        inputWrap.addView(inputGlass, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        searchInput = new EditText(activity);
        searchInput.setId(View.generateViewId());
        voiceBtn.setId(View.generateViewId());
        randomBtn.setNextFocusDownId(searchInput.getId());
        accentBtn.setNextFocusDownId(searchInput.getId());
        closeBtn.setNextFocusDownId(searchInput.getId());
        voiceBtn.setNextFocusUpId(randomBtn.getId());
        voiceBtn.setNextFocusRightId(searchInput.getId());
        searchInput.setNextFocusLeftId(voiceBtn.getId());
        searchInput.setNextFocusUpId(randomBtn.getId());
        searchInput.setHint("Speak or type any movie or TV series...");
        searchInput.setHintTextColor(0x88B4C6E0);
        searchInput.setTextColor(Color.WHITE);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setBackground(null);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.022f);
        searchInput.setPadding(Math.round(screenW * 0.016f), Math.round(screenH * 0.014f),
                Math.round(screenW * 0.016f), Math.round(screenH * 0.014f));
        searchInput.setOnFocusChangeListener((v, hasFocus) -> {
            inputGlass.setSpecStrength(hasFocus ? 1.15f : 0.65f);
            inputGlass.setTintColor(hasFocus ? 0xE01A2945 : 0xCC131E33);
        });
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN)) {
                runSearchNow(Collections.singletonList(searchInput.getText().toString()));
                return true;
            }
            return false;
        });
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (!suppressTextSearch) {
                    scheduleDebouncedSearch(s != null ? s.toString() : "");
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        inputWrap.addView(searchInput, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        inputRow.addView(inputWrap, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irLp.bottomMargin = Math.round(screenH * 0.014f);
        root.addView(inputRow, irLp);

        // --- STATUS + ALTERNATE ACCENT HYPOTHESES BAR ---
        statusLabel = new TextView(activity);
        statusLabel.setText("Press OK on Voice Search and speak any movie or TV series title");
        statusLabel.setTextColor(0xFFA7BBD9);
        statusLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0168f);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.bottomMargin = Math.round(screenH * 0.008f);
        root.addView(statusLabel, stLp);

        hypothesisBar = new LinearLayout(activity);
        hypothesisBar.setOrientation(LinearLayout.HORIZONTAL);
        hypothesisBar.setGravity(Gravity.CENTER_VERTICAL);
        hypothesisBar.setClipChildren(false);
        hypothesisBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams hbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hbLp.bottomMargin = Math.round(screenH * 0.012f);
        root.addView(hypothesisBar, hbLp);

        // --- RESULTS AREA (Strictly Clipped Below Search Bar — zero scroll overlap!) ---
        resultsScroll = new ScrollView(activity);
        resultsScroll.setVerticalScrollBarEnabled(false);
        resultsScroll.setSmoothScrollingEnabled(true);
        resultsScroll.setClipChildren(true);
        resultsScroll.setClipToPadding(true);
        resultsScroll.setClipToOutline(true);
        resultsScroll.setOutlineProvider(ViewOutlineProvider.BOUNDS);

        resultsContainer = new LinearLayout(activity);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        resultsContainer.setClipChildren(false);
        resultsContainer.setClipToPadding(false);
        int resPadX = Math.round(screenW * 0.008f);
        resultsContainer.setPadding(resPadX, Math.round(screenH * 0.010f),
                resPadX, Math.round(screenH * 0.032f));

        resultsScroll.addView(resultsContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(resultsScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        outer.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dialog.setContentView(outer);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams wlp = win.getAttributes();
            wlp.width = Math.round(screenW * 0.86f);
            wlp.height = Math.round(screenH * 0.84f);
            wlp.dimAmount = 0.78f;
            wlp.gravity = Gravity.CENTER;
            win.setAttributes(wlp);
        }

        dialog.setOnDismissListener(d -> {
            stopVoiceListening();
            if (pendingDebounce != null) handler.removeCallbacks(pendingDebounce);
        });

        // Show curated Movies & TV Series immediately before typing/speaking (ZERO apps!)
        showInitialSuggestions();
        prefetchRemoteMoviePoolIfNeeded();

        dialog.show();
        voiceBtn.post(() -> voiceBtn.requestFocus());
    }

    void dismiss() {
        stopVoiceListening();
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    /**
     * Called by MainActivity when RecognizerIntent voice result returns.
     */
    void onExternalVoiceResults(ArrayList<String> matches) {
        isListening = false;
        styleVoiceButton(voiceBtn != null && voiceBtn.hasFocus(), false);
        if (matches == null || matches.isEmpty()) {
            setStatus("Didn't catch that — try speaking clearly or switch Accent mode");
            return;
        }
        applyVoiceHypotheses(matches);
    }

    /**
     * Called by MainActivity right after RECORD_AUDIO runtime permission is granted.
     */
    void onRecordAudioPermissionGranted() {
        if (isShowing()) {
            startVoiceSearch();
        }
    }

    private void startVoiceSearch() {
        if (callback != null && !callback.hasRecordAudioPermission()) {
            // Still works immediately via system RecognizerIntent (no permission needed),
            // and also requests RECORD_AUDIO so future taps use instant inline listening!
            Intent intent = buildRecognizerIntent();
            if (intent.resolveActivity(activity.getPackageManager()) != null) {
                setStatus("Listening via Google Voice Search...");
                callback.onRequestSystemVoiceIntent(intent);
                return;
            }
            callback.requestRecordAudioPermission();
            return;
        }

        // Prefer instant inline SpeechRecognizer (zero jarring screen jump + live partial text!)
        if (SpeechRecognizer.isRecognitionAvailable(activity)) {
            try {
                stopVoiceListening();
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(activity);
                speechRecognizer.setRecognitionListener(new RecognitionListener() {
                    @Override
                    public void onReadyForSpeech(Bundle params) {
                        isListening = true;
                        styleVoiceButton(voiceBtn != null && voiceBtn.hasFocus(), true);
                        setStatus("Listening now — say any movie or TV series...");
                        pulseVoiceIcon(true);
                    }

                    @Override public void onBeginningOfSpeech() {
                        setStatus("Hearing your voice...");
                    }

                    @Override public void onRmsChanged(float rmsdB) {}
                    @Override public void onBufferReceived(byte[] buffer) {}

                    @Override public void onEndOfSpeech() {
                        setStatus("Matching movie & TV series titles...");
                    }

                    @Override
                    public void onError(int error) {
                        boolean shouldFallback = (error == SpeechRecognizer.ERROR_AUDIO
                                || error == SpeechRecognizer.ERROR_CLIENT
                                || error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                                || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                                || error == SpeechRecognizer.ERROR_SERVER);
                        stopVoiceListening();
                        if (shouldFallback && callback != null) {
                            Intent fallback = buildRecognizerIntent();
                            if (fallback.resolveActivity(activity.getPackageManager()) != null) {
                                setStatus("Opening Google Voice Search...");
                                callback.onRequestSystemVoiceIntent(fallback);
                                return;
                            }
                        }
                        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            setStatus("No speech detected — tap Voice Search and speak closer to the remote mic");
                        } else {
                            setStatus("Voice recognition paused — tap Voice Search to retry");
                        }
                    }

                    @Override
                    public void onResults(Bundle results) {
                        ArrayList<String> matches = (results != null)
                                ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        stopVoiceListening();
                        if (matches != null && !matches.isEmpty()) {
                            applyVoiceHypotheses(matches);
                        } else {
                            setStatus("No match heard — try again or switch Accent mode");
                        }
                    }

                    @Override
                    public void onPartialResults(Bundle partialResults) {
                        if (partialResults == null) return;
                        ArrayList<String> partial = partialResults.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION);
                        if (partial != null && !partial.isEmpty()) {
                            String heard = cleanVoiceCommand(partial.get(0));
                            if (!heard.isEmpty()) {
                                setStatus("Hearing: \"" + heard + "\"...");
                            }
                        }
                    }

                    @Override public void onEvent(int eventType, Bundle params) {}
                });
                isListening = true;
                styleVoiceButton(voiceBtn != null && voiceBtn.hasFocus(), true);
                setStatus("Starting microphone...");
                speechRecognizer.startListening(buildRecognizerIntent());
                return;
            } catch (Throwable ignored) {
                stopVoiceListening();
            }
        }

        // Seamless fallback to Google Voice Search IntentActivity
        if (callback != null) {
            Intent intent = buildRecognizerIntent();
            if (intent.resolveActivity(activity.getPackageManager()) != null) {
                setStatus("Listening via Google Voice Search...");
                callback.onRequestSystemVoiceIntent(intent);
                return;
            }
        }
        setStatus("Voice service unavailable — type any movie or TV series name");
    }

    private Intent buildRecognizerIntent() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a movie or TV series name");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 8);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L);

        String mode = LauncherPrefs.getVoiceAccentMode(activity);
        if (LauncherPrefs.VOICE_EN.equals(mode)) {
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US");
            i.putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", new String[]{"en-GB", "en-IN", "en-AU"});
        } else if (LauncherPrefs.VOICE_AR_EN.equals(mode)) {
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB");
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-GB");
            i.putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", new String[]{"ar-AE", "ar-SA", "en-US"});
        } else {
            // Auto Multi-Accent: uses device/Google multilingual ASR + extra English & Arabic hints!
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
            i.putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES",
                    new String[]{"en-US", "en-GB", "en-IN", "ar-AE"});
        }
        return i;
    }

    private void stopVoiceListening() {
        isListening = false;
        pulseVoiceIcon(false);
        if (speechRecognizer != null) {
            try {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
            } catch (Throwable ignored) {
            }
            speechRecognizer = null;
        }
        if (voiceBtn != null) {
            styleVoiceButton(voiceBtn.hasFocus(), false);
        }
    }

    private void pulseVoiceIcon(boolean active) {
        if (voiceIcon == null) return;
        voiceIcon.animate().cancel();
        if (!active) {
            voiceIcon.setScaleX(1f);
            voiceIcon.setScaleY(1f);
            voiceIcon.setAlpha(1f);
            return;
        }
        voiceIcon.animate().scaleX(1.22f).scaleY(1.22f).alpha(0.65f).setDuration(420)
                .withEndAction(() -> {
                    if (isListening && voiceIcon != null) {
                        voiceIcon.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(420)
                                .withEndAction(() -> {
                                    if (isListening) pulseVoiceIcon(true);
                                }).start();
                    }
                }).start();
    }

    private void applyVoiceHypotheses(List<String> rawMatches) {
        lastHypotheses.clear();
        List<String> cleaned = new ArrayList<>();
        for (String r : rawMatches) {
            String c = cleanVoiceCommand(r);
            if (!c.isEmpty() && !containsIgnoreCase(cleaned, c)) {
                cleaned.add(c);
            }
        }
        if (cleaned.isEmpty()) {
            setStatus("Didn't catch a movie or series title — try again");
            return;
        }
        lastHypotheses.addAll(cleaned);
        String best = cleaned.get(0);

        if (pendingDebounce != null) handler.removeCallbacks(pendingDebounce);
        if (searchInput != null) {
            searchInput.setText(best);
            searchInput.setSelection(best.length());
        }
        rebuildHypothesisChips(cleaned);
        runSearchNow(cleaned);
    }

    private void rebuildHypothesisChips(List<String> hyps) {
        if (hypothesisBar == null) return;
        hypothesisBar.removeAllViews();
        if (hyps == null || hyps.size() <= 1) {
            hypothesisBar.setVisibility(View.GONE);
            return;
        }
        TextView lbl = new TextView(activity);
        lbl.setText("Heard: ");
        lbl.setTextColor(0xFF8AA2C4);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
        hypothesisBar.addView(lbl);

        int maxChips = Math.min(4, hyps.size());
        for (int i = 0; i < maxChips; i++) {
            final String hText = hyps.get(i);
            TextView chip = makeGlassPillButton(hText);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
            int px = Math.round(screenW * 0.011f);
            int py = Math.round(screenH * 0.0055f);
            chip.setPadding(px, py, px, py);
            chip.setOnClickListener(v -> {
                if (navSounds != null) navSounds.playSelect();
                if (searchInput != null) {
                    searchInput.setText(hText);
                    searchInput.setSelection(hText.length());
                }
                runSearchNow(Collections.singletonList(hText));
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(screenW * 0.007f));
            hypothesisBar.addView(chip, lp);
        }
        hypothesisBar.setVisibility(View.VISIBLE);
    }

    private void scheduleDebouncedSearch(String raw) {
        if (pendingDebounce != null) handler.removeCallbacks(pendingDebounce);
        final String trimmed = cleanVoiceCommand(raw);
        if (trimmed.isEmpty()) {
            if (hypothesisBar != null) hypothesisBar.setVisibility(View.GONE);
            showInitialSuggestions();
            return;
        }
        pendingDebounce = () -> runSearchNow(Collections.singletonList(trimmed));
        handler.postDelayed(pendingDebounce, 240L);
    }

    private void runSearchNow(List<String> queries) {
        final int seq = ++searchSeq;
        List<String> cleanedQueries = new ArrayList<>();
        for (String q : queries) {
            String c = cleanVoiceCommand(q);
            if (c.length() >= 2 && !containsIgnoreCase(cleanedQueries, c)) {
                cleanedQueries.add(c);
            }
        }
        if (cleanedQueries.isEmpty()) {
            showInitialSuggestions();
            return;
        }
        String primary = cleanedQueries.get(0);
        setStatus("Searching movies & TV series for \"" + primary + "\"...");

        // 1. Immediate fuzzy local search across Continue Watching, Library, Watch Later, Highlights
        Map<String, MovieResult> merged = new LinkedHashMap<>();
        collectLocalFuzzyMatches(cleanedQueries, merged);
        renderResultsGrid(new ArrayList<>(merged.values()), primary, true);

        // 2. Live Cinemeta multi-hypothesis search (Movies + TV Series ONLY!)
        ContinueWatchingStore.searchCinemetaMultiAsync(cleanedQueries, hits -> {
            if (seq != searchSeq || !isShowing()) return;
            for (ContinueWatchingStore.SearchHit hit : hits) {
                if (hit == null || hit.id == null || hit.id.isEmpty()) continue;
                int score = bestFuzzyScore(cleanedQueries, hit.name);
                if (!merged.containsKey(hit.id)) {
                    String kind = "series".equalsIgnoreCase(hit.type) ? "TV Series" : "Movie";
                    String yr = (hit.year != null && !hit.year.isEmpty()) ? ("  •  " + hit.year) : "";
                    merged.put(hit.id, new MovieResult(
                            hit.id, hit.type, hit.name, hit.year, kind + yr,
                            "Nuvio", hit.backgroundUrl, hit.posterUrl, "",
                            hit.stremioUri, -1, -1, score));
                }
            }
            List<MovieResult> sorted = new ArrayList<>(merged.values());
            Collections.sort(sorted, (a, b) -> Integer.compare(b.matchScore, a.matchScore));
            if (sorted.isEmpty()) {
                setStatus("No movies or TV series found for \"" + primary + "\" — try Voice Search again");
            } else {
                setStatus(sorted.size() + " movie & TV series matches for \"" + primary + "\"  •  Click to open directly");
            }
            renderResultsGrid(sorted, primary, false);
        });
    }

    private void showInitialSuggestions() {
        Map<String, MovieResult> picks = new LinkedHashMap<>();
        for (ContinueWatchingStore.Item cw : ContinueWatchingStore.getAll(activity)) {
            String imdb = extractImdbId(cw.mediaId, cw.deepLinkUri);
            if (imdb.isEmpty()) continue;
            String type = !cw.mediaType.isEmpty() ? cw.mediaType : extractTypeFromUri(cw.deepLinkUri);
            picks.put(imdb, new MovieResult(
                    imdb, type, cw.title, "", cw.formatRemaining(),
                    "Continue", cw.posterUrl, cw.posterUrl, cw.logoUrl,
                    cw.deepLinkUri, -1, -1, 100));
            if (picks.size() >= 4) break;
        }
        for (HighlightsRepository.Highlight h : localHighlights) {
            if (h == null || "fallback".equals(h.type)) continue;
            String imdb = extractImdbId(h.id, h.stremioUri);
            if (imdb.isEmpty() || picks.containsKey(imdb)) continue;
            String kind = "series".equalsIgnoreCase(h.type) ? "TV Series" : "Movie";
            String yr = (h.year != null && !h.year.isEmpty()) ? ("  •  " + h.year) : "";
            picks.put(imdb, new MovieResult(
                    imdb, h.type, h.title, h.year, kind + yr,
                    "Trending", h.backgroundUrl, h.posterUrl, h.logoUrl,
                    h.stremioUri, -1, -1, 80));
            if (picks.size() >= 12) break;
        }
        setStatus("Tap Voice Search to speak any movie or TV series, or pick from suggestions below");
        renderResultsGrid(new ArrayList<>(picks.values()), "", false);
    }

    private void collectLocalFuzzyMatches(List<String> queries, Map<String, MovieResult> out) {
        // Continue Watching
        for (ContinueWatchingStore.Item cw : ContinueWatchingStore.getAll(activity)) {
            int score = bestFuzzyScore(queries, cw.title);
            if (score >= 42) {
                String imdb = extractImdbId(cw.mediaId, cw.deepLinkUri);
                String key = !imdb.isEmpty() ? imdb : cw.id;
                String type = !cw.mediaType.isEmpty() ? cw.mediaType : extractTypeFromUri(cw.deepLinkUri);
                out.put(key, new MovieResult(
                        imdb, type, cw.title, "", cw.formatRemaining(),
                        "Continue", cw.posterUrl, cw.posterUrl, cw.logoUrl,
                        cw.deepLinkUri, -1, -1, score + 12));
            }
        }
        // Synced Nuvio Library
        SyncedLibraryStore.Snapshot snap = SyncedLibraryStore.getSnapshot(activity);
        if (snap != null && snap.items != null) {
            for (SyncedLibraryStore.Item it : snap.items) {
                int score = bestFuzzyScore(queries, it.title);
                if (score >= 42) {
                    String imdb = extractImdbId(it.id, it.deepLinkUri);
                    String key = !imdb.isEmpty() ? imdb : it.id;
                    if (!out.containsKey(key)) {
                        String kind = "series".equalsIgnoreCase(it.type) ? "TV Series" : "Movie";
                        String sub = (it.metaLine != null && !it.metaLine.isEmpty()) ? it.metaLine : kind;
                        out.put(key, new MovieResult(
                                imdb, it.type, it.title, "", sub,
                                "Library", it.backgroundUrl, it.posterUrl, "",
                                it.deepLinkUri, -1, -1, score + 8));
                    }
                }
            }
        }
        // Watch Later
        for (WatchLaterStore.Item wl : WatchLaterStore.getAll(activity)) {
            int score = bestFuzzyScore(queries, wl.title);
            if (score >= 42) {
                String imdb = extractImdbId(wl.id, wl.stremioUri);
                String key = !imdb.isEmpty() ? imdb : wl.id;
                if (!out.containsKey(key)) {
                    String kind = "series".equalsIgnoreCase(wl.type) ? "TV Series" : "Movie";
                    String sub = (wl.metaLine != null && !wl.metaLine.isEmpty()) ? wl.metaLine : kind;
                    out.put(key, new MovieResult(
                            imdb, wl.type, wl.title, "", sub,
                            "Watch Later", wl.backgroundUrl, wl.posterUrl, "",
                            wl.stremioUri, -1, -1, score + 6));
                }
            }
        }
        // Hero Highlights
        for (HighlightsRepository.Highlight h : localHighlights) {
            if (h == null || "fallback".equals(h.type)) continue;
            int score = bestFuzzyScore(queries, h.title);
            if (score >= 42) {
                String imdb = extractImdbId(h.id, h.stremioUri);
                String key = !imdb.isEmpty() ? imdb : h.title.toLowerCase(Locale.US);
                if (!out.containsKey(key)) {
                    String kind = "series".equalsIgnoreCase(h.type) ? "TV Series" : "Movie";
                    out.put(key, new MovieResult(
                            imdb, h.type, h.title, h.year, kind + (h.year != null && !h.year.isEmpty() ? "  •  " + h.year : ""),
                            "Trending", h.backgroundUrl, h.posterUrl, h.logoUrl,
                            h.stremioUri, -1, -1, score + 4));
                }
            }
        }
    }

    private void renderResultsGrid(List<MovieResult> list, String query, boolean stillLoading) {
        if (resultsContainer == null) return;
        resultsContainer.removeAllViews();

        if (list.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(stillLoading ? "Searching live movie & TV catalog..."
                    : "No matching movies or TV series yet. Try speaking the title with Voice Search.");
            empty.setTextColor(0xFF91A6C7);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
            empty.setPadding(Math.round(screenW * 0.01f), Math.round(screenH * 0.04f), 0, 0);
            resultsContainer.addView(empty);
            return;
        }

        int cols = 4;
        int dialogInnerW = Math.round(screenW * 0.80f);
        int gap = Math.round(screenW * 0.013f);
        int cardW = (dialogInnerW - (cols - 1) * gap) / cols;
        int cardH = Math.round(cardW * 0.56f);

        int maxItems = Math.min(list.size(), 16);
        LinearLayout currentRow = null;
        for (int i = 0; i < maxItems; i++) {
            final int colIdx = i % cols;
            if (colIdx == 0) {
                currentRow = new LinearLayout(activity);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                currentRow.setClipChildren(false);
                currentRow.setClipToPadding(false);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = Math.round(screenH * 0.020f);
                resultsContainer.addView(currentRow, rLp);
            }
            MovieResult item = list.get(i);
            View card = buildMovieResultCard(item, cardW, cardH, colIdx == cols - 1 ? 0 : gap,
                    colIdx == 0, colIdx == cols - 1 || i == maxItems - 1);
            currentRow.addView(card);
        }
    }

    private View buildMovieResultCard(MovieResult item, int cardW, int cardH, int marginEnd,
                                      boolean leftEdge, boolean rightEdge) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(true);
        wrap.setClickable(true);
        wrap.setSoundEffectsEnabled(false);

        float rad = screenH * 0.016f;
        FrameLayout card = new FrameLayout(activity);
        card.setClipToOutline(true);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
            }
        });
        GradientDrawable baseBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF1A253A, 0xFF0E1524});
        baseBg.setCornerRadius(rad);
        card.setBackground(baseBg);

        SmartPosterView img = new SmartPosterView(activity);
        card.addView(img, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (!item.backdropUrl.isEmpty() || !item.posterUrl.isEmpty() || item.id.startsWith("tt")) {
            final String tag = "sr_" + item.id + "_" + item.title;
            img.setTag(tag);
            String bgPref = (!item.backdropUrl.isEmpty() && !item.backdropUrl.contains("/poster/"))
                    ? item.backdropUrl : "";
            String metahubBg = item.id.startsWith("tt")
                    ? ("https://images.metahub.space/background/medium/" + item.id + "/img") : null;
            String metahubPoster = item.id.startsWith("tt")
                    ? ("https://images.metahub.space/poster/medium/" + item.id + "/img") : null;
            ImageLoader.loadWithTripleFallback(
                    !bgPref.isEmpty() ? bgPref : metahubBg,
                    !item.posterUrl.isEmpty() ? item.posterUrl : item.backdropUrl,
                    metahubPoster, null, 440, 248, bmp -> {
                if (bmp != null && tag.equals(img.getTag())) {
                    img.setPosterBitmap(bmp);
                }
            });
        }

        View scrim = new View(activity);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x18000000, 0x26000000, 0xCC070B14}));
        card.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView badge = new TextView(activity);
        badge.setText("series".equalsIgnoreCase(item.type) ? "TV Series" : "Movie");
        badge.setTextColor(Color.WHITE);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0125f);
        int bpX = Math.round(cardW * 0.042f);
        int bpY = Math.round(cardH * 0.028f);
        badge.setPadding(bpX, bpY, bpX, bpY);
        GradientDrawable bBg = new GradientDrawable();
        bBg.setColor("series".equalsIgnoreCase(item.type) ? 0xC43B4CC0 : 0xC4101B32);
        bBg.setCornerRadius(screenH * 0.018f);
        bBg.setStroke(1, 0x44FFFFFF);
        badge.setBackground(bBg);
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.gravity = Gravity.TOP | Gravity.START;
        bLp.setMargins(Math.round(cardW * 0.045f), Math.round(cardH * 0.06f), 0, 0);
        card.addView(badge, bLp);

        TextView subTv = new TextView(activity);
        subTv.setText(item.subtitle);
        subTv.setTextColor(0xFFDCE7FB);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.013f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams sLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.gravity = Gravity.BOTTOM | Gravity.START;
        sLp.setMargins(Math.round(cardW * 0.045f), 0, Math.round(cardW * 0.045f), Math.round(cardH * 0.06f));
        card.addView(subTv, sLp);

        RadialBloomOverlay bloom = new RadialBloomOverlay(activity, rad, false);
        card.addView(bloom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        wrap.addView(card, new LinearLayout.LayoutParams(cardW, cardH));

        TextView title = new TextView(activity);
        title.setText(item.title);
        title.setTextColor(0xFFD5DDF0);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0168f);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = Math.round(screenH * 0.007f);
        wrap.addView(title, tLp);

        wrap.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            bloom.setFocusedAnimated(hasFocus, MotionEngine.FOCUS_IN_EASE);
            title.setTextColor(hasFocus ? Color.WHITE : 0xFFD5DDF0);
            title.setTypeface(Typeface.create(hasFocus ? "sans-serif-medium" : "sans-serif",
                    hasFocus ? Typeface.BOLD : Typeface.NORMAL));
            MotionEngine.animateCardFocus(card, hasFocus, MotionEngine.TILE_FOCUS_SCALE);
            v.setZ(hasFocus ? 20f : 0f);
        });
        wrap.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    MotionEngine.recordDpadDirection(-1, 0);
                    if (leftEdge) {
                        MotionEngine.triggerBoundaryBounce(card, View.FOCUS_LEFT);
                        if (navSounds != null) navSounds.playLimit();
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    MotionEngine.recordDpadDirection(1, 0);
                    if (rightEdge) {
                        MotionEngine.triggerBoundaryBounce(card, View.FOCUS_RIGHT);
                        if (navSounds != null) navSounds.playLimit();
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    MotionEngine.recordDpadDirection(0, -1);
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    MotionEngine.recordDpadDirection(0, 1);
                }
            }
            return false;
        });
        wrap.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            LauncherPrefs.recordBrowsedGenres(activity, item.subtitle + " " + item.title);
            dismiss();
            if (callback != null) callback.onOpenMovieOrSeries(item);
        });
        wrap.setOnLongClickListener(v -> {
            if (callback != null) callback.onToggleWatchLater(item);
            return true;
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(marginEnd);
        wrap.setLayoutParams(lp);
        return wrap;
    }

    private TextView makeUnifiedPillButton(String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setSoundEffectsEnabled(false);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0172f);
        int px = Math.round(screenW * 0.0145f);
        int py = Math.round(screenH * 0.0095f);
        tv.setPadding(px, py, px, py);
        tv.setMinHeight(Math.round(screenH * 0.044f));
        styleUnifiedGlassPill(tv, false, false);
        tv.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            boolean accentBorder = Boolean.TRUE.equals(tv.getTag());
            styleUnifiedGlassPill(tv, hasFocus, accentBorder);
            MotionEngine.animateCardFocus(v, hasFocus, 1.05f);
        });
        return tv;
    }

    private void styleUnifiedGlassPill(TextView tv, boolean focused, boolean savedAccent) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        if (focused) {
            d.setColor(Color.WHITE);
            d.setStroke(2, Color.WHITE);
            tv.setTextColor(0xFF0A0F1A);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        } else {
            d.setColor(0x6616233A);
            d.setStroke(1, savedAccent ? 0xAA93C5FD : 0x4EFFFFFF);
            tv.setTextColor(savedAccent ? 0xFFBFDBFE : 0xFFEBF2FF);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        tv.setBackground(d);
    }

    private void attachPillBoundaryBounce(View pill, boolean leftEdge, boolean rightEdge, boolean topEdge) {
        pill.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (leftEdge && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    MotionEngine.triggerBoundaryBounce(v, View.FOCUS_LEFT);
                    if (navSounds != null) navSounds.playLimit();
                    return true;
                }
                if (rightEdge && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    MotionEngine.triggerBoundaryBounce(v, View.FOCUS_RIGHT);
                    if (navSounds != null) navSounds.playLimit();
                    return true;
                }
                if (topEdge && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    MotionEngine.triggerBoundaryBounce(v, View.FOCUS_UP);
                    if (navSounds != null) navSounds.playLimit();
                    return true;
                }
            }
            return false;
        });
    }

    private TextView makeGlassPillButton(String text) {
        return makeUnifiedPillButton(text);
    }

    // =========================================================================
    // USER-ALGORITHM RANDOM MOVIE ENGINE (Generates a fresh tailored movie on every click!)
    // =========================================================================
    private static final String[] KNOWN_GENRES = {
            "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime",
            "Documentary", "Drama", "Family", "Fantasy", "History", "Horror",
            "Music", "Mystery", "Romance", "Science Fiction", "Sci-Fi", "Sport",
            "Thriller", "War", "Western"
    };

    private void prefetchRemoteMoviePoolIfNeeded() {
        Map<String, Integer> gw = buildUserGenreProfile();
        List<String> topGenres = extractTopGenres(gw, 3);
        String sig = TextUtils.join(",", topGenres);
        long now = System.currentTimeMillis();
        if (cachedRemoteMovies != null && !cachedRemoteMovies.isEmpty()
                && sig.equals(cachedGenreSig)
                && (now - cachedRemoteMoviesAt) < 30 * 60_000L) {
            return;
        }
        if (remoteMoviesLoading) return;
        remoteMoviesLoading = true;
        RANDOM_EXEC.execute(() -> {
            List<RandomCandidate> fetched = fetchDiscoveryMovieCatalogs(topGenres);
            if (!fetched.isEmpty()) {
                cachedRemoteMovies = fetched;
                cachedGenreSig = sig;
                cachedRemoteMoviesAt = System.currentTimeMillis();
            }
            remoteMoviesLoading = false;
        });
    }

    private void generateRandomMoviePick(boolean focusWatchAction) {
        if (hypothesisBar != null) hypothesisBar.setVisibility(View.GONE);
        // Cancel any pending text search debounce & clear stale typed query cleanly without re-triggering TextWatcher
        if (pendingDebounce != null) handler.removeCallbacks(pendingDebounce);
        ++searchSeq;
        if (searchInput != null && searchInput.getText().length() > 0) {
            suppressTextSearch = true;
            searchInput.setText("");
            suppressTextSearch = false;
        }

        Map<String, Integer> genreWeights = buildUserGenreProfile();
        List<String> topGenres = extractTopGenres(genreWeights, 4);
        String sig = TextUtils.join(",", topGenres.subList(0, Math.min(3, topGenres.size())));

        // If remote discovery pool hasn't loaded yet for user's taste genres, fetch live discovery catalogs first!
        if (cachedRemoteMovies == null || cachedRemoteMovies.isEmpty()) {
            setStatus("Discovering new movies matched to your watch & browsing history...");
            RANDOM_EXEC.execute(() -> {
                List<RandomCandidate> fetched = fetchDiscoveryMovieCatalogs(topGenres);
                if (!fetched.isEmpty()) {
                    cachedRemoteMovies = fetched;
                    cachedGenreSig = sig;
                    cachedRemoteMoviesAt = System.currentTimeMillis();
                }
                handler.post(() -> {
                    if (isShowing()) {
                        if (cachedRemoteMovies != null && !cachedRemoteMovies.isEmpty()) {
                            pickAndRenderDiscoveryMovie(genreWeights, topGenres, focusWatchAction);
                        } else {
                            // Offline fallback: pick from fresh trending highlights excluding library/CW
                            pickAndRenderDiscoveryMovie(genreWeights, topGenres, focusWatchAction);
                        }
                    }
                });
            });
            return;
        }

        pickAndRenderDiscoveryMovie(genreWeights, topGenres, focusWatchAction);
        prefetchRemoteMoviePoolIfNeeded();
    }

    private void pickAndRenderDiscoveryMovie(Map<String, Integer> genreWeights, List<String> topGenres,
                                             boolean focusWatchAction) {
        Set<String> ownedIds = new HashSet<>();
        Set<String> ownedTitles = new HashSet<>();
        collectOwnedUserMovies(ownedIds, ownedTitles);

        // Strictly build a pool of TOTALLY NEW movies NOT in user's Library, Watch Later, or Continue Watching!
        List<RandomCandidate> freshPool = buildFreshDiscoveryPool(ownedIds, ownedTitles);
        if (freshPool.isEmpty()) {
            setStatus("Connect to Wi-Fi to discover new movies tailored to your taste");
            return;
        }

        List<RandomCandidate> unseen = new ArrayList<>();
        for (RandomCandidate c : freshPool) {
            if (!seenRandomIds.contains(c.id)) unseen.add(c);
        }
        if (unseen.isEmpty()) {
            seenRandomIds.clear();
            unseen.addAll(freshPool);
        }

        final Map<String, Integer> scoreMap = new HashMap<>();
        for (RandomCandidate c : unseen) {
            scoreMap.put(c.id, scoreDiscoveryCandidate(c, genreWeights, topGenres));
        }
        Collections.sort(unseen, (a, b) -> Integer.compare(
                scoreMap.get(b.id) != null ? scoreMap.get(b.id) : 0,
                scoreMap.get(a.id) != null ? scoreMap.get(a.id) : 0));

        // Sample randomly across a broad top-64 affinity band so every click brings a genuinely fresh new movie!
        int band = Math.min(64, unseen.size());
        int totalW = 0;
        int[] weights = new int[band];
        for (int i = 0; i < band; i++) {
            int s = Math.max(10, scoreMap.get(unseen.get(i).id) != null ? scoreMap.get(unseen.get(i).id) : 12);
            int w = s + Math.max(4, (band - i));
            weights[i] = w;
            totalW += w;
        }
        int pickIdx = 0;
        int roll = randomRng.nextInt(Math.max(1, totalW));
        int acc = 0;
        for (int i = 0; i < band; i++) {
            acc += weights[i];
            if (roll < acc) {
                pickIdx = i;
                break;
            }
        }

        RandomCandidate chosen = unseen.get(pickIdx);
        seenRandomIds.add(chosen.id);
        randomRollCount++;

        // Build 4 diverse fresh companion picks (randomly chosen from top affinity band so they stay fresh too!)
        List<RandomCandidate> compPool = new ArrayList<>();
        for (int i = 0; i < Math.min(40, unseen.size()); i++) {
            if (i != pickIdx) compPool.add(unseen.get(i));
        }
        Collections.shuffle(compPool, randomRng);
        List<MovieResult> companions = new ArrayList<>();
        for (int i = 0; i < Math.min(4, compPool.size()); i++) {
            companions.add(toMovieResult(compPool.get(i), 90 - i));
        }

        setStatus("Fresh movie discovery based on your watch & browsing history  •  Press Random for another");
        renderRandomSpotlight(chosen, companions, focusWatchAction);
    }

    private Map<String, Integer> buildUserGenreProfile() {
        Map<String, Integer> weights = new HashMap<>();
        // 1. Continue Watching titles (strongest real-time watch history signal: +5)
        for (ContinueWatchingStore.Item cw : ContinueWatchingStore.getAll(activity)) {
            addGenreHits(weights, cw.subtitle, 5);
            addGenreHits(weights, cw.title, 2);
        }
        // 2. Browsing & Search history (recent movies/genres user explored: +4)
        String browsed = LauncherPrefs.getBrowsedGenreHistory(activity);
        if (browsed != null && !browsed.isEmpty()) {
            addGenreHits(weights, browsed, 4);
        }
        // 3. Watch Later titles (explicit user interest: +3)
        for (WatchLaterStore.Item wl : WatchLaterStore.getAll(activity)) {
            addGenreHits(weights, wl.metaLine, 3);
        }
        // 4. Synced Nuvio Library (used ONLY to learn user's favorite genres — never recycled as picks!)
        SyncedLibraryStore.Snapshot snap = SyncedLibraryStore.getSnapshot(activity);
        if (snap != null && snap.items != null) {
            for (SyncedLibraryStore.Item it : snap.items) {
                addGenreHits(weights, it.metaLine, 2);
            }
        }
        // 5. Local Highlights baseline if history is sparse
        if (weights.isEmpty()) {
            for (HighlightsRepository.Highlight h : localHighlights) {
                if (h != null && !"fallback".equals(h.type)) {
                    addGenreHits(weights, h.genresLine + " " + h.metaLine, 1);
                }
            }
        }
        return weights;
    }

    private void collectOwnedUserMovies(Set<String> ids, Set<String> normTitles) {
        for (ContinueWatchingStore.Item cw : ContinueWatchingStore.getAll(activity)) {
            String imdb = extractImdbId(cw.mediaId, cw.deepLinkUri);
            if (!imdb.isEmpty()) ids.add(imdb);
            String nt = normalize(cw.title);
            if (!nt.isEmpty()) normTitles.add(nt);
        }
        SyncedLibraryStore.Snapshot snap = SyncedLibraryStore.getSnapshot(activity);
        if (snap != null && snap.items != null) {
            for (SyncedLibraryStore.Item it : snap.items) {
                if (it == null) continue;
                String imdb = extractImdbId(it.id, it.deepLinkUri);
                if (!imdb.isEmpty()) ids.add(imdb);
                String nt = normalize(it.title);
                if (!nt.isEmpty()) normTitles.add(nt);
            }
        }
        for (WatchLaterStore.Item wl : WatchLaterStore.getAll(activity)) {
            if (wl == null) continue;
            String imdb = extractImdbId(wl.id, wl.stremioUri);
            if (!imdb.isEmpty()) ids.add(imdb);
            String nt = normalize(wl.title);
            if (!nt.isEmpty()) normTitles.add(nt);
        }
    }

    private List<RandomCandidate> buildFreshDiscoveryPool(Set<String> ownedIds, Set<String> ownedTitles) {
        Map<String, RandomCandidate> byId = new LinkedHashMap<>();

        // 1. Live Multi-Genre + Recent Releases + Popular Discovery Catalogs (strictly excluding user's own Library/CW/WL!)
        List<RandomCandidate> remote = cachedRemoteMovies;
        if (remote != null) {
            for (RandomCandidate r : remote) {
                if (r.id.isEmpty() || byId.containsKey(r.id)) continue;
                if (ownedIds.contains(r.id) || ownedTitles.contains(normalize(r.title))) continue;
                byId.put(r.id, r);
            }
        }

        // 2. Fresh Trending & Upcoming Movies from Highlights (also strictly excluding user's own Library/CW/WL!)
        for (HighlightsRepository.Highlight h : localHighlights) {
            if (h == null || !"movie".equalsIgnoreCase(h.type)) continue;
            String imdb = extractImdbId(h.id, h.stremioUri);
            if (imdb.isEmpty() || byId.containsKey(imdb)) continue;
            if (ownedIds.contains(imdb) || ownedTitles.contains(normalize(h.title))) continue;
            String bg = (h.backgroundUrl != null && !h.backgroundUrl.contains("/poster/"))
                    ? h.backgroundUrl : ("https://images.metahub.space/background/large/" + imdb + "/img");
            byId.put(imdb, new RandomCandidate(
                    imdb, h.title, h.year, h.imdbRating,
                    !h.genresLine.isEmpty() ? h.genresLine : extractGenresString(h.metaLine),
                    h.description, bg, h.posterUrl, h.logoUrl,
                    !h.stremioUri.isEmpty() ? h.stremioUri : ("stremio:///detail/movie/" + imdb),
                    "Discovery"));
        }

        return new ArrayList<>(byId.values());
    }

    private int scoreDiscoveryCandidate(RandomCandidate c, Map<String, Integer> genreWeights, List<String> topGenres) {
        int score = 18;
        String gLower = c.genres.toLowerCase(Locale.US);
        int genreMatchBonus = 0;
        for (Map.Entry<String, Integer> e : genreWeights.entrySet()) {
            if (gLower.contains(e.getKey().toLowerCase(Locale.US))) {
                genreMatchBonus += Math.min(26, e.getValue() * 4);
            }
        }
        score += Math.min(58, genreMatchBonus);

        // Acclaimed quality + fresh release boost so discoveries feel current & diverse (not just 1970s classics!)
        try {
            if (!c.rating.isEmpty()) {
                float r = Float.parseFloat(c.rating.replaceAll("[^0-9.]", ""));
                if (r >= 6.2f && r <= 10.0f) score += Math.round((r - 5.8f) * 5f);
            }
            if (!c.year.isEmpty()) {
                int y = Integer.parseInt(c.year.substring(0, Math.min(4, c.year.length())));
                if (y >= 2018) score += 14;
                else if (y >= 2005) score += 8;
            }
        } catch (Throwable ignored) {
        }

        if ("Genre Match".equals(c.originTag) || "New Release".equals(c.originTag)) {
            score += 10;
        }
        // Light controlled jitter so repeated openings explore different corners of the user's taste!
        score += randomRng.nextInt(14);
        return Math.max(6, score);
    }

    private static void addGenreHits(Map<String, Integer> map, String text, int weight) {
        if (text == null || text.isEmpty()) return;
        String lower = text.toLowerCase(Locale.US);
        for (String g : KNOWN_GENRES) {
            if (lower.contains(g.toLowerCase(Locale.US))) {
                String canonical = "Sci-Fi".equals(g) ? "Science Fiction" : g;
                Integer prev = map.get(canonical);
                map.put(canonical, (prev != null ? prev : 0) + weight);
            }
        }
    }

    private static List<String> extractTopGenres(Map<String, Integer> weights, int limit) {
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(weights.entrySet());
        Collections.sort(entries, (a, b) -> Integer.compare(b.getValue(), a.getValue()));
        List<String> top = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, entries.size()); i++) {
            top.add(entries.get(i).getKey());
        }
        return top;
    }

    private MovieResult toMovieResult(RandomCandidate c, int score) {
        StringBuilder sub = new StringBuilder();
        if (!c.year.isEmpty()) sub.append(c.year);
        if (!c.rating.isEmpty()) {
            if (sub.length() > 0) sub.append("  •  ");
            sub.append("IMDb ").append(c.rating);
        }
        if (!c.genres.isEmpty()) {
            if (sub.length() > 0) sub.append("  •  ");
            sub.append(c.genres);
        }
        if (sub.length() == 0) sub.append("Movie");
        return new MovieResult(
                c.id, "movie", c.title, c.year, sub.toString(),
                c.originTag, c.backdropUrl, c.posterUrl, c.logoUrl,
                c.stremioUri, -1, -1, score);
    }

    private void renderRandomSpotlight(RandomCandidate chosen, List<MovieResult> companions,
                                       boolean focusWatchAction) {
        if (resultsContainer == null) return;
        resultsContainer.removeAllViews();
        if (resultsScroll != null) resultsScroll.scrollTo(0, 0);

        final MovieResult chosenResult = toMovieResult(chosen, 100);
        int dialogInnerW = Math.round(screenW * 0.785f);
        float cardRad = screenH * 0.022f;

        // --- FEATURED RANDOM PICK SPOTLIGHT HERO BANNER (True 16:9 Cinema Stage — zero zoom/head crop!) ---
        FrameLayout heroWrap = new FrameLayout(activity);
        heroWrap.setClipChildren(true);
        heroWrap.setClipToPadding(true);
        heroWrap.setClipToOutline(true);
        heroWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cardRad);
            }
        });
        GradientDrawable heroBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0E172A, 0xFF090F1D});
        heroBg.setCornerRadius(cardRad);
        heroBg.setStroke(1, 0x3DFFFFFF);
        heroWrap.setBackground(heroBg);

        int heroH = Math.round(screenH * 0.335f);

        // Right-aligned 16:9 HD backdrop stage with head-safe upper-third framing & seamless left feather
        SpotlightBackdropView backdropStage = new SpotlightBackdropView(activity);
        heroWrap.addView(backdropStage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        String preferredBg = (!chosen.backdropUrl.isEmpty() && !chosen.backdropUrl.contains("/poster/"))
                ? ImageLoader.upgradeImageUrl(chosen.backdropUrl, true) : "";
        String metahubBg = chosen.id.startsWith("tt")
                ? ("https://images.metahub.space/background/large/" + chosen.id + "/img") : null;
        String metahubPoster = chosen.id.startsWith("tt")
                ? ("https://images.metahub.space/poster/medium/" + chosen.id + "/img") : null;
        final String bgTag = "rnd_" + chosen.id + "_" + randomRollCount;
        backdropStage.setTag(bgTag);
        // Request 1280x720 (>= 960 triggers true HD /w1280/ TMDB & full-res Metahub backdrop!)
        ImageLoader.loadWithTripleFallback(
                !preferredBg.isEmpty() ? preferredBg : metahubBg,
                !preferredBg.isEmpty() ? metahubBg : chosen.posterUrl,
                !chosen.posterUrl.isEmpty() ? chosen.posterUrl : metahubPoster,
                null, 1280, 720, bmp -> {
            if (bmp != null && bgTag.equals(backdropStage.getTag())) {
                backdropStage.setBackdrop(bmp);
            }
        });

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        int cPadX = Math.round(screenW * 0.024f);
        int cPadY = Math.round(screenH * 0.020f);
        // Keep text cleanly inside the left dark stage so title & synopsis never overlap subjects on the right!
        int rightClearance = Math.round(dialogInnerW * 0.45f);
        content.setPadding(cPadX, cPadY, rightClearance, cPadY);

        // Movie Title (clean, zero "PICK #1" badge banner per user request!)
        TextView titleTv = new TextView(activity);
        titleTv.setText(chosen.title);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.038f);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setShadowLayer(10f, 0f, 2f, 0x99000000);
        content.addView(titleTv);

        // Metadata line (Year • IMDb • Genres)
        TextView metaTv = new TextView(activity);
        metaTv.setText(chosenResult.subtitle);
        metaTv.setTextColor(0xFFD8E4FA);
        metaTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        metaTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0175f);
        metaTv.setSingleLine(true);
        metaTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtLp.topMargin = Math.round(screenH * 0.007f);
        content.addView(metaTv, mtLp);

        // Synopsis (cleanly bounded in left column)
        if (!chosen.description.isEmpty()) {
            TextView descTv = new TextView(activity);
            descTv.setText(chosen.description);
            descTv.setTextColor(0xFFB3C4DF);
            descTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
            descTv.setLineSpacing(screenH * 0.003f, 1f);
            descTv.setMaxLines(2);
            descTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.topMargin = Math.round(screenH * 0.010f);
            content.addView(descTv, dLp);
        }

        // Action Buttons Row: [Watch Now]  [Another Random]  [+ Watch Later] — 100% Unified Liquid Glass Pills!
        LinearLayout actionsRow = new LinearLayout(activity);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.CENTER_VERTICAL);
        actionsRow.setClipChildren(false);
        actionsRow.setClipToPadding(false);

        TextView watchBtn = makeUnifiedPillButton("Watch Now");
        watchBtn.setId(View.generateViewId());
        watchBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            LauncherPrefs.recordBrowsedGenres(activity, chosen.genres + " " + chosen.title);
            dismiss();
            if (callback != null) callback.onOpenMovieOrSeries(chosenResult);
        });
        LinearLayout.LayoutParams wbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wbLp.setMarginEnd(Math.round(screenW * 0.009f));
        actionsRow.addView(watchBtn, wbLp);

        TextView rollAgainBtn = makeUnifiedPillButton("Another Random");
        rollAgainBtn.setId(View.generateViewId());
        rollAgainBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            generateRandomMoviePick(true);
        });
        LinearLayout.LayoutParams raLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        raLp.setMarginEnd(Math.round(screenW * 0.009f));
        actionsRow.addView(rollAgainBtn, raLp);

        boolean alreadySaved = WatchLaterStore.contains(activity, chosen.id);
        TextView wlBtn = makeUnifiedPillButton(alreadySaved ? "Saved ✓" : "+ Watch Later");
        wlBtn.setId(View.generateViewId());
        wlBtn.setTag(alreadySaved);
        styleUnifiedGlassPill(wlBtn, false, alreadySaved);
        wlBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            if (callback != null) callback.onToggleWatchLater(chosenResult);
            boolean nowSaved = WatchLaterStore.contains(activity, chosen.id);
            wlBtn.setTag(nowSaved);
            wlBtn.setText(nowSaved ? "Saved ✓" : "+ Watch Later");
            styleUnifiedGlassPill(wlBtn, wlBtn.hasFocus(), nowSaved);
        });
        actionsRow.addView(wlBtn);

        // Explicit consistent D-pad navigation & boundary bounce across the 3 Hero action buttons
        watchBtn.setNextFocusLeftId(watchBtn.getId());
        watchBtn.setNextFocusRightId(rollAgainBtn.getId());
        rollAgainBtn.setNextFocusLeftId(watchBtn.getId());
        rollAgainBtn.setNextFocusRightId(wlBtn.getId());
        wlBtn.setNextFocusLeftId(rollAgainBtn.getId());
        wlBtn.setNextFocusRightId(wlBtn.getId());
        if (voiceBtn != null && searchInput != null) {
            watchBtn.setNextFocusUpId(voiceBtn.getId());
            rollAgainBtn.setNextFocusUpId(searchInput.getId());
            wlBtn.setNextFocusUpId(searchInput.getId());
        }
        attachPillBoundaryBounce(watchBtn, true, false, false);
        attachPillBoundaryBounce(wlBtn, false, true, false);

        View.OnFocusChangeListener heroBtnScrollTop = (v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            boolean accentBorder = Boolean.TRUE.equals(((TextView) v).getTag());
            styleUnifiedGlassPill((TextView) v, hasFocus, accentBorder);
            MotionEngine.animateCardFocus(v, hasFocus, 1.05f);
            if (hasFocus && resultsScroll != null) resultsScroll.smoothScrollTo(0, 0);
        };
        watchBtn.setOnFocusChangeListener(heroBtnScrollTop);
        rollAgainBtn.setOnFocusChangeListener(heroBtnScrollTop);
        wlBtn.setOnFocusChangeListener(heroBtnScrollTop);

        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = Math.round(screenH * 0.022f);
        content.addView(actionsRow, actLp);

        heroWrap.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams hwLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heroH);
        hwLp.topMargin = Math.round(screenH * 0.002f);
        hwLp.bottomMargin = Math.round(screenH * 0.016f);
        resultsContainer.addView(heroWrap, hwLp);

        // --- COMPANION ROW: More New Movies Matching Your Taste ---
        if (!companions.isEmpty()) {
            TextView moreHdr = new TextView(activity);
            moreHdr.setText("More Movies Matching Your Taste");
            moreHdr.setTextColor(0xFFC5D4EC);
            moreHdr.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            moreHdr.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0180f);
            LinearLayout.LayoutParams mhLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mhLp.bottomMargin = Math.round(screenH * 0.010f);
            resultsContainer.addView(moreHdr, mhLp);

            int cols = 4;
            int gap = Math.round(screenW * 0.013f);
            int cardW = (dialogInnerW - (cols - 1) * gap) / cols;
            int cardH = Math.round(cardW * 0.54f);

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            View[] compCards = new View[companions.size()];
            for (int i = 0; i < companions.size(); i++) {
                View c = buildMovieResultCard(companions.get(i), cardW, cardH,
                        i == companions.size() - 1 ? 0 : gap, i == 0, i == companions.size() - 1);
                c.setId(View.generateViewId());
                compCards[i] = c;
                row.addView(c);
            }
            // Explicit consistent Up/Down/Left/Right focus between Hero buttons and the 4 cards below!
            for (int i = 0; i < compCards.length; i++) {
                compCards[i].setNextFocusLeftId(i > 0 ? compCards[i - 1].getId() : compCards[i].getId());
                compCards[i].setNextFocusRightId(i < compCards.length - 1 ? compCards[i + 1].getId() : compCards[i].getId());
                compCards[i].setNextFocusUpId(i == 0 ? watchBtn.getId() : (i == 1 ? rollAgainBtn.getId() : wlBtn.getId()));
                compCards[i].setNextFocusDownId(compCards[i].getId());
            }
            watchBtn.setNextFocusDownId(compCards[0].getId());
            rollAgainBtn.setNextFocusDownId(compCards[Math.min(1, compCards.length - 1)].getId());
            wlBtn.setNextFocusDownId(compCards[Math.min(2, compCards.length - 1)].getId());

            resultsContainer.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (focusWatchAction) {
            rollAgainBtn.post(rollAgainBtn::requestFocus);
        }
    }

    private static List<RandomCandidate> fetchDiscoveryMovieCatalogs(List<String> topGenres) {
        List<String[]> sources = new ArrayList<>();
        // 1. Genre-targeted live Cinemeta discovery catalogs tailored to user's actual top genres!
        if (topGenres != null) {
            for (int i = 0; i < Math.min(3, topGenres.size()); i++) {
                String g = topGenres.get(i);
                if (g == null || g.isEmpty()) continue;
                String apiGenre = "Science Fiction".equals(g) ? "Sci-Fi" : g;
                try {
                    String enc = java.net.URLEncoder.encode(apiGenre, "UTF-8").replace("+", "%20");
                    sources.add(new String[]{
                            "https://v3-cinemeta.strem.io/catalog/movie/top/genre=" + enc + ".json",
                            "Genre Match"
                    });
                } catch (Throwable ignored) {
                }
            }
        }
        // 2. Fresh recent releases, Nuvio popular/upcoming/trending, & Cinemeta discovery catalogs!
        sources.add(new String[]{"https://catalog.nuvio.tv/catalog/movie/popular-movies.json", "Popular"});
        sources.add(new String[]{"https://catalog.nuvio.tv/catalog/movie/new-and-upcoming-movies.json", "New Release"});
        sources.add(new String[]{"https://catalog.nuvio.tv/catalog/movie/trending-movies.json", "Trending"});
        sources.add(new String[]{"https://v3-cinemeta.strem.io/catalog/movie/year.json", "New Release"});
        sources.add(new String[]{"https://cinemeta-catalogs.strem.io/top/catalog/movie/top.json", "Top Rated"});

        Map<String, RandomCandidate> map = new LinkedHashMap<>();
        for (String[] src : sources) {
            String urlStr = src[0];
            String tag = src[1];
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(4500);
                conn.setReadTimeout(6500);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11; TV)");
                if (conn.getResponseCode() != 200) continue;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (InputStream is = conn.getInputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    int total = 0;
                    while ((n = is.read(buf)) != -1) {
                        total += n;
                        if (total > 2_500_000) break;
                        baos.write(buf, 0, n);
                    }
                }
                JSONObject root = new JSONObject(baos.toString(StandardCharsets.UTF_8.name()));
                JSONArray metas = root.optJSONArray("metas");
                if (metas == null) continue;
                int lim = Math.min(metas.length(), 85);
                for (int i = 0; i < lim; i++) {
                    JSONObject m = metas.optJSONObject(i);
                    if (m == null) continue;
                    String id = m.optString("id", m.optString("imdb_id", ""));
                    String name = m.optString("name", "").trim();
                    if (!id.startsWith("tt") || name.isEmpty() || map.containsKey(id)) continue;
                    String year = m.optString("releaseInfo", m.optString("year", ""));
                    String rating = m.optString("imdbRating", "");
                    String desc = m.optString("description", "");
                    String rawBg = m.optString("background", "");
                    String bg = (!rawBg.isEmpty() && !rawBg.contains("/poster/"))
                            ? ImageLoader.upgradeImageUrl(rawBg, true) : "";
                    String poster = ImageLoader.upgradeImageUrl(m.optString("poster", ""), false);
                    if (bg == null || bg.isEmpty()) {
                        bg = "https://images.metahub.space/background/large/" + id + "/img";
                    }
                    StringBuilder gSb = new StringBuilder();
                    JSONArray ga = m.optJSONArray("genres");
                    if (ga != null) {
                        for (int g = 0; g < Math.min(3, ga.length()); g++) {
                            if (g > 0) gSb.append(", ");
                            gSb.append(ga.optString(g));
                        }
                    }
                    map.put(id, new RandomCandidate(
                            id, name, year, rating, gSb.toString(), desc,
                            bg, poster, m.optString("logo", ""),
                            "stremio:///detail/movie/" + id, tag));
                }
            } catch (Throwable ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return new ArrayList<>(map.values());
    }

    private static String parseYearFromMeta(String meta) {
        if (meta == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(19\\d\\d|20\\d\\d)\\b").matcher(meta);
        return m.find() ? m.group(1) : "";
    }

    private static String parseImdbFromMeta(String meta) {
        if (meta == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)IMDb\\s*([0-9]\\.[0-9])").matcher(meta);
        return m.find() ? m.group(1) : "";
    }

    private static String extractGenresString(String meta) {
        if (meta == null || meta.isEmpty()) return "";
        String lower = meta.toLowerCase(Locale.US);
        StringBuilder sb = new StringBuilder();
        for (String g : KNOWN_GENRES) {
            if (lower.contains(g.toLowerCase(Locale.US))) {
                String canonical = "Sci-Fi".equals(g) ? "Science Fiction" : g;
                if (sb.indexOf(canonical) >= 0) continue;
                if (sb.length() > 0) sb.append(", ");
                sb.append(canonical);
            }
        }
        return sb.toString();
    }

    private void styleVoiceButton(boolean focused, boolean listening) {
        if (voiceBtn == null) return;
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        if (listening) {
            d.setColor(0xFFE11D48);
            d.setStroke(3, Color.WHITE);
            voiceLabel.setText("Listening...");
            voiceLabel.setTextColor(Color.WHITE);
            voiceIcon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        } else if (focused) {
            d.setColor(Color.WHITE);
            d.setStroke(2, 0xFF93C5FD);
            voiceLabel.setText("Voice Search");
            voiceLabel.setTextColor(0xFF0A0F1A);
            voiceIcon.setColorFilter(0xFF0A0F1A, PorterDuff.Mode.SRC_IN);
        } else {
            d.setColor(0xFF2563EB);
            d.setStroke(1, 0x6693C5FD);
            voiceLabel.setText("Voice Search");
            voiceLabel.setTextColor(Color.WHITE);
            voiceIcon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        }
        voiceBtn.setBackground(d);
    }

    private void cycleAccentMode() {
        String cur = LauncherPrefs.getVoiceAccentMode(activity);
        String next;
        if (LauncherPrefs.VOICE_AUTO.equals(cur)) next = LauncherPrefs.VOICE_EN;
        else if (LauncherPrefs.VOICE_EN.equals(cur)) next = LauncherPrefs.VOICE_AR_EN;
        else next = LauncherPrefs.VOICE_AUTO;
        LauncherPrefs.setVoiceAccentMode(activity, next);
        if (accentBtn != null) accentBtn.setText(formatAccentLabel(next));
        setStatus("Voice recognition set to " + formatAccentLabel(next));
    }

    private String formatAccentLabel(String mode) {
        if (LauncherPrefs.VOICE_EN.equals(mode)) return "Accent: English (Intl)";
        if (LauncherPrefs.VOICE_AR_EN.equals(mode)) return "Accent: Arabic + EN";
        return "Accent: Auto Multi";
    }

    private void setStatus(String s) {
        if (statusLabel != null) statusLabel.setText(s);
    }

    // =========================================================================
    // ACCENT-RESILIENT VOICE CLEANING & FUZZY / PHONETIC SCORING
    // =========================================================================
    private static String cleanVoiceCommand(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        s = s.replaceAll("(?i)^(play|watch|open|search for|search|find|show me|movie|series|tv show|film)\\s+", "");
        s = s.replaceAll("(?i)\\s+(movie|film|series|tv show|full movie)$", "");
        return s.trim();
    }

    private static boolean containsIgnoreCase(List<String> list, String target) {
        for (String s : list) {
            if (s.equalsIgnoreCase(target)) return true;
        }
        return false;
    }

    private static int bestFuzzyScore(List<String> queries, String candidate) {
        if (candidate == null || candidate.isEmpty()) return 0;
        String candNorm = normalize(candidate);
        String candSkel = consonantSkeleton(candNorm);
        int best = 0;
        for (int idx = 0; idx < queries.size(); idx++) {
            String qNorm = normalize(queries.get(idx));
            if (qNorm.isEmpty()) continue;
            int rankBonus = Math.max(0, 8 - idx * 2);
            if (candNorm.equals(qNorm)) {
                best = Math.max(best, 100 + rankBonus);
            } else if (candNorm.startsWith(qNorm)) {
                best = Math.max(best, 88 + rankBonus);
            } else if (candNorm.contains(qNorm)) {
                best = Math.max(best, 76 + rankBonus);
            } else {
                // Token overlap + accent-tolerant Levenshtein + phonetic consonant skeleton!
                String qSkel = consonantSkeleton(qNorm);
                if (qSkel.length() >= 3 && candSkel.contains(qSkel)) {
                    best = Math.max(best, 72 + rankBonus);
                }
                int dist = levenshtein(qNorm, candNorm);
                int maxLen = Math.max(qNorm.length(), candNorm.length());
                int sim = Math.round(100f * (1f - ((float) dist / Math.max(1, maxLen))));
                if (sim >= 55) {
                    best = Math.max(best, sim + rankBonus);
                }
            }
        }
        return best;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.US).replaceAll("[^a-z0-9\\u0600-\\u06FF ]", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private static String consonantSkeleton(String norm) {
        // Maps similar accented consonants (p/b, v/f, c/k/q, z/s) & drops vowels for accent resilience!
        StringBuilder sb = new StringBuilder();
        char prev = 0;
        for (int i = 0; i < norm.length(); i++) {
            char c = norm.charAt(i);
            if (c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u' || c == 'h' || c == 'y' || c == ' ') continue;
            if (c == 'p') c = 'b';
            else if (c == 'v') c = 'f';
            else if (c == 'c' || c == 'q') c = 'k';
            else if (c == 'z') c = 's';
            if (c != prev) {
                sb.append(c);
                prev = c;
            }
        }
        return sb.toString();
    }

    private static int levenshtein(String a, String b) {
        int la = Math.min(a.length(), 48);
        int lb = Math.min(b.length(), 48);
        int[] prev = new int[lb + 1];
        int[] curr = new int[lb + 1];
        for (int j = 0; j <= lb; j++) prev[j] = j;
        for (int i = 1; i <= la; i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= lb; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev; prev = curr; curr = tmp;
        }
        return prev[lb];
    }

    static String extractImdbId(String directId, String uri) {
        if (directId != null && directId.startsWith("tt")) {
            int colon = directId.indexOf(':');
            return colon > 0 ? directId.substring(0, colon) : directId;
        }
        if (uri != null && uri.contains("tt")) {
            int idx = uri.indexOf("tt");
            String tail = uri.substring(idx);
            int end = 0;
            while (end < tail.length() && (end < 2 || Character.isDigit(tail.charAt(end)))) end++;
            if (end >= 7) return tail.substring(0, end);
        }
        return "";
    }

    static String extractTypeFromUri(String uri) {
        if (uri != null && uri.toLowerCase(Locale.US).contains("/series/")) return "series";
        return "movie";
    }

    /**
     * Right-aligned 16:9 Cinema Stage for the Search Random Pick Hero Banner:
     * - Preserves true 16:9 movie proportion (zero 4.2:1 stretching or vertical over-zoom!).
     * - Applies head-safe upper-third framing (0.20f vertical bias) so faces are never cut off.
     * - Smoothly feathers the left edge and bottom into the dark Liquid Glass card with cached shaders.
     */
    private static final class SpotlightBackdropView extends View {
        private static final int STAGE_BG = 0xFF0A1120;
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint leftFeatherPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bottomScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint topScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix drawMatrix = new Matrix();
        private final RectF dstRect = new RectF();
        private Bitmap bitmap;
        private int cachedW = -1, cachedH = -1;

        SpotlightBackdropView(Context ctx) {
            super(ctx);
        }

        void setBackdrop(Bitmap bmp) {
            this.bitmap = bmp;
            setAlpha(0f);
            invalidate();
            animate().cancel();
            animate().alpha(1f).setDuration(240).start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            rebuildStageGeometry(w, h);
        }

        private void rebuildStageGeometry(int w, int h) {
            if (w <= 0 || h <= 0) return;
            cachedW = w;
            cachedH = h;
            // Exact 16:9 stage anchored flush right (natural proportion: ~718x394 inside 1536x394 banner!)
            float stageW = Math.min(w * 0.62f, Math.max(h * 1.80f, w * 0.50f));
            float left = w - stageW;
            dstRect.set(left, 0f, w, h);

            // Multi-stop silky left-edge feather melting backdrop seamlessly into dark text column
            float featherEnd = left + stageW * 0.42f;
            leftFeatherPaint.setShader(new LinearGradient(
                    left - 4f, 0f, featherEnd, 0f,
                    new int[]{0xFF0A1120, 0xF00A1120, 0xB80A1120, 0x420A1120, 0x000A1120},
                    new float[]{0f, 0.22f, 0.48f, 0.78f, 1f},
                    Shader.TileMode.CLAMP));

            bottomScrimPaint.setShader(new LinearGradient(
                    0f, h * 0.58f, 0f, h,
                    new int[]{0x000A1120, 0x7A0A1120, 0xCC0A1120},
                    new float[]{0f, 0.62f, 1f},
                    Shader.TileMode.CLAMP));

            topScrimPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h * 0.20f,
                    new int[]{0x440A1120, 0x000A1120},
                    new float[]{0f, 1f},
                    Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (w != cachedW || h != cachedH) rebuildStageGeometry(w, h);

            canvas.drawColor(STAGE_BG);

            if (bitmap != null && !bitmap.isRecycled()) {
                int bw = bitmap.getWidth();
                int bh = bitmap.getHeight();
                if (bw > 0 && bh > 0) {
                    float dstW = dstRect.width();
                    float dstH = dstRect.height();
                    float scale;
                    float dx, dy;

                    if (bw < bh) {
                        // Portrait poster fallback: fit height cleanly on right without blurry extreme zoom
                        scale = Math.max(dstH / bh, (dstW * 0.65f) / bw);
                        dx = dstRect.right - bw * scale;
                        dy = dstRect.top + (dstH - bh * scale) * 0.16f;
                    } else {
                        // Widescreen backdrop: exact 16:9 fill with head-safe upper-third bias (0.20f)!
                        scale = Math.max(dstW / bw, dstH / bh);
                        dx = dstRect.left + (dstW - bw * scale) * 0.5f;
                        dy = dstRect.top + (dstH - bh * scale) * 0.20f;
                    }

                    drawMatrix.reset();
                    drawMatrix.setScale(scale, scale);
                    drawMatrix.postTranslate(dx, dy);

                    int save = canvas.save();
                    canvas.clipRect(dstRect);
                    canvas.drawBitmap(bitmap, drawMatrix, bmpPaint);
                    canvas.restoreToCount(save);
                }
            }

            // Solid base fill left of image + silky feathered transitions
            canvas.drawRect(0f, 0f, dstRect.left + 2f, h, leftFeatherPaint);
            canvas.drawRect(dstRect.left - 4f, 0f, dstRect.right, h, leftFeatherPaint);
            canvas.drawRect(0f, h * 0.58f, w, h, bottomScrimPaint);
            canvas.drawRect(0f, 0f, w, h * 0.20f, topScrimPaint);
        }
    }
}
