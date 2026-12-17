package com.aleksandar_damnjanovic.forge_node;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tab 2: AI Assistant (Voice & Text)
 * - Supports Gemini, ChatGPT (OpenAI), xAI Grok, Anthropic Claude, and LM Studio / Local OpenAI servers
 * - Uses bundled forge-node-skill/SKILL.md and executes AU commands via /api/au/command
 * - Supports Android voice input (SpeechRecognizer / RecognizerIntent) and optional TTS spoken replies
 */
public class AiAssistantActivity extends BaseForgeActivity {

    private static final int REQ_RECORD_AUDIO = 401;
    private static final int REQ_SPEECH_INTENT = 402;

    private AiConfigStore aiStore;
    private final List<AiAgentRunner.ChatTurn> chatHistory = new ArrayList<>();
    private final AtomicBoolean requestInFlight = new AtomicBoolean(false);
    private AtomicBoolean currentCancelFlag = new AtomicBoolean(false);

    private LinearLayout topControlsBar;
    private LinearLayout providerChip;
    private TextView tvProviderChip;
    private ImageView btnSettings;
    private ImageView btnTtsToggle;
    private ImageView btnClearChat;

    private ScrollView chatScroll;
    private LinearLayout chatList;
    private TextView tvLiveStatus;

    private LinearLayout composerBar;
    private ImageView btnMic;
    private EditText inpPrompt;
    private ImageView btnSend;

    private SpeechRecognizer speechRecognizer;
    private boolean isListening = false;
    private TextToSpeech tts;
    private boolean ttsReady = false;

    @Override
    protected String getScreenTitle() {
        return "AI Assistant";
    }

    @Override
    protected String getScreenSubtitle() {
        return "Voice & Text Control · Forge Node Skill";
    }

    @Override
    protected int getNavTabIndex() {
        return 1;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;

        aiStore = new AiConfigStore(this);
        initTts();
        buildUi();
        applyNativeTheme();
        refreshProviderChip();
        renderChatMessages();
    }

    private void initTts() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int res = tts.setLanguage(Locale.getDefault());
                ttsReady = (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED);
                if (!ttsReady) {
                    tts.setLanguage(Locale.US);
                    ttsReady = true;
                }
            }
        });
    }

    private void buildUi() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout content = getContentContainer();

        // Top AI Control Bar
        topControlsBar = new LinearLayout(this);
        topControlsBar.setOrientation(LinearLayout.HORIZONTAL);
        topControlsBar.setGravity(Gravity.CENTER_VERTICAL);
        topControlsBar.setPadding((int) (12 * d), (int) (8 * d), (int) (12 * d), (int) (8 * d));

        providerChip = new LinearLayout(this);
        providerChip.setOrientation(LinearLayout.HORIZONTAL);
        providerChip.setGravity(Gravity.CENTER_VERTICAL);
        providerChip.setPadding((int) (10 * d), (int) (7 * d), (int) (10 * d), (int) (7 * d));
        providerChip.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        providerChip.setOnClickListener(v -> openAiSettingsDialog(null));

        tvProviderChip = new TextView(this);
        tvProviderChip.setTextSize(12f);
        tvProviderChip.setTypeface(Typeface.DEFAULT_BOLD);
        tvProviderChip.setSingleLine(true);
        providerChip.addView(tvProviderChip);
        topControlsBar.addView(providerChip);

        btnTtsToggle = makeIconBtn(R.drawable.ic_papirus_volume_off, "Toggle spoken replies", d);
        LinearLayout.LayoutParams ttsLp = (LinearLayout.LayoutParams) btnTtsToggle.getLayoutParams();
        ttsLp.leftMargin = (int) (6 * d);
        btnTtsToggle.setOnClickListener(v -> {
            boolean next = !aiStore.isSpeakReplies();
            aiStore.setSpeakReplies(next);
            if (!next && tts != null) {
                tts.stop();
            }
            applyNativeTheme();
            Toast.makeText(this, next ? "Spoken replies ON" : "Spoken replies OFF", Toast.LENGTH_SHORT).show();
        });
        topControlsBar.addView(btnTtsToggle);

        btnSettings = makeIconBtn(R.drawable.ic_papirus_config_none, "AI Provider Settings", d);
        LinearLayout.LayoutParams setLp = (LinearLayout.LayoutParams) btnSettings.getLayoutParams();
        setLp.leftMargin = (int) (6 * d);
        btnSettings.setOnClickListener(v -> openAiSettingsDialog(null));
        topControlsBar.addView(btnSettings);

        btnClearChat = makeIconBtn(R.drawable.ic_papirus_trash, "Clear chat", d);
        LinearLayout.LayoutParams clrLp = (LinearLayout.LayoutParams) btnClearChat.getLayoutParams();
        clrLp.leftMargin = (int) (6 * d);
        btnClearChat.setOnClickListener(v -> {
            if (requestInFlight.get()) return;
            chatHistory.clear();
            if (tts != null) tts.stop();
            renderChatMessages();
        });
        topControlsBar.addView(btnClearChat);

        content.addView(topControlsBar);

        // Chat Feed
        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        chatList = new LinearLayout(this);
        chatList.setOrientation(LinearLayout.VERTICAL);
        chatList.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (12 * d));
        chatScroll.addView(chatList);
        content.addView(chatScroll);

        // Live Status Indicator
        tvLiveStatus = new TextView(this);
        tvLiveStatus.setVisibility(View.GONE);
        tvLiveStatus.setTextSize(12f);
        tvLiveStatus.setTypeface(Typeface.MONOSPACE);
        tvLiveStatus.setPadding((int) (14 * d), (int) (6 * d), (int) (14 * d), (int) (6 * d));
        content.addView(tvLiveStatus);

        // Bottom Composer Bar
        composerBar = new LinearLayout(this);
        composerBar.setOrientation(LinearLayout.HORIZONTAL);
        composerBar.setGravity(Gravity.BOTTOM);
        composerBar.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));

        btnMic = makeIconBtn(R.drawable.ic_papirus_mic, "Voice input", d);
        LinearLayout.LayoutParams micLp = new LinearLayout.LayoutParams((int) (42 * d), (int) (42 * d));
        micLp.rightMargin = (int) (8 * d);
        btnMic.setLayoutParams(micLp);
        btnMic.setOnClickListener(v -> onMicClicked());
        composerBar.addView(btnMic);

        inpPrompt = new EditText(this);
        inpPrompt.setHint("Ask or command Forge Node…");
        inpPrompt.setTextSize(14f);
        inpPrompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        inpPrompt.setMaxLines(4);
        inpPrompt.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        inpPrompt.setLayoutParams(inpLp);
        composerBar.addView(inpPrompt);

        btnSend = makeIconBtn(R.drawable.ic_papirus_send, "Send message", d);
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams((int) (42 * d), (int) (42 * d));
        sendLp.leftMargin = (int) (8 * d);
        btnSend.setLayoutParams(sendLp);
        btnSend.setOnClickListener(v -> {
            if (requestInFlight.get()) {
                currentCancelFlag.set(true);
                tvLiveStatus.setText("Cancelling…");
            } else {
                String msg = inpPrompt.getText().toString().trim();
                if (!msg.isEmpty()) {
                    inpPrompt.setText("");
                    sendUserMessage(msg);
                }
            }
        });
        composerBar.addView(btnSend);

        content.addView(composerBar);
    }

    private ImageView makeIconBtn(int resId, String desc, float d) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription(desc);
        TooltipCompat.setTooltipText(iv, desc);
        int pad = (int) (7 * d);
        iv.setPadding(pad, pad, pad, pad);
        iv.setLayoutParams(new LinearLayout.LayoutParams((int) (38 * d), (int) (38 * d)));
        iv.setClickable(true);
        iv.setFocusable(true);
        return iv;
    }

    @Override
    protected void onThemeUpdated(ThemeEngine.Palette p, String uiStyle) {
        if (topControlsBar == null) return;
        float cardRadius = ThemeEngine.getCornerRadiusDp(uiStyle, false);
        float btnRadius = ThemeEngine.getCornerRadiusDp(uiStyle, true);

        topControlsBar.setBackgroundColor(p.bgCard);
        ThemeEngine.styleRoundedBox(providerChip, p.bgInput, p.border, btnRadius, 2);
        tvProviderChip.setTextColor(p.textMain);

        boolean speakOn = aiStore.isSpeakReplies();
        btnTtsToggle.setImageResource(speakOn ? R.drawable.ic_papirus_volume_on : R.drawable.ic_papirus_volume_off);
        btnTtsToggle.clearColorFilter();
        ThemeEngine.styleRoundedBox(btnTtsToggle, speakOn ? p.primary : p.bgHover, speakOn ? p.primary : p.border, btnRadius, speakOn ? 0 : 2);

        btnSettings.clearColorFilter();
        ThemeEngine.styleRoundedBox(btnSettings, p.bgHover, p.border, btnRadius, 2);

        btnClearChat.clearColorFilter();
        ThemeEngine.styleRoundedBox(btnClearChat, p.bgHover, p.border, btnRadius, 2);

        chatScroll.setBackgroundColor(p.bgApp);
        tvLiveStatus.setBackgroundColor(p.bgPanel);
        tvLiveStatus.setTextColor(p.warning);

        composerBar.setBackgroundColor(p.bgPanel);
        btnMic.clearColorFilter();
        if (isListening) {
            ThemeEngine.styleRoundedBox(btnMic, p.danger, p.danger, btnRadius, 0);
        } else {
            ThemeEngine.styleRoundedBox(btnMic, p.bgHover, p.border, btnRadius, 2);
        }

        ThemeEngine.styleRoundedBox(inpPrompt, p.bgInput, p.border, cardRadius, 2);
        inpPrompt.setTextColor(p.textMain);
        inpPrompt.setHintTextColor(p.textMuted);

        btnSend.clearColorFilter();
        if (requestInFlight.get()) {
            btnSend.setImageResource(R.drawable.ic_papirus_stop);
            TooltipCompat.setTooltipText(btnSend, "Stop request");
            ThemeEngine.styleRoundedBox(btnSend, p.danger, p.danger, btnRadius, 0);
        } else {
            btnSend.setImageResource(R.drawable.ic_papirus_send);
            TooltipCompat.setTooltipText(btnSend, "Send message");
            ThemeEngine.styleRoundedBox(btnSend, p.primary, p.primary, btnRadius, 0);
        }

        renderChatMessages();
    }

    private void refreshProviderChip() {
        AiConfigStore.AiProfile active = aiStore.getActiveProfile();
        if (active == null || !active.isReady()) {
            tvProviderChip.setText("Configure AI Provider ⚙");
        } else {
            tvProviderChip.setText(active.provider.displayName + " · " + active.model);
        }
    }

    private void renderChatMessages() {
        if (chatList == null) return;
        chatList.removeAllViews();

        float d = getResources().getDisplayMetrics().density;
        ThemeEngine.Palette p = ThemeEngine.getPalette(session.getColorTheme());
        String uiStyle = session.getUiStyle();
        float cardRadius = ThemeEngine.getCornerRadiusDp(uiStyle, false);
        float btnRadius = ThemeEngine.getCornerRadiusDp(uiStyle, true);

        if (chatHistory.isEmpty()) {
            LinearLayout emptyCard = new LinearLayout(this);
            emptyCard.setOrientation(LinearLayout.VERTICAL);
            emptyCard.setPadding((int) (16 * d), (int) (16 * d), (int) (16 * d), (int) (16 * d));
            ThemeEngine.styleRoundedBox(emptyCard, p.bgCard, p.border, cardRadius, 2);

            TextView heading = new TextView(this);
            heading.setText("Forge Node AI Assistant");
            heading.setTextSize(16f);
            heading.setTypeface(Typeface.DEFAULT_BOLD);
            heading.setTextColor(p.textMain);
            emptyCard.addView(heading);

            AiConfigStore.AiProfile active = aiStore.getActiveProfile();
            TextView sub = new TextView(this);
            if (active == null || !active.isReady()) {
                sub.setText("Configure Gemini, ChatGPT, Grok, Claude, or local LM Studio to query and command your Forge Node system via voice or text.");
            } else {
                sub.setText("Connected with " + active.name + " (" + active.model + "). Ask about sensors, switches, programs, or give commands by voice or text.");
            }
            sub.setTextSize(13f);
            sub.setTextColor(p.textMuted);
            sub.setPadding(0, (int) (6 * d), 0, (int) (12 * d));
            emptyCard.addView(sub);

            if (active == null || !active.isReady()) {
                TextView btnSetup = new TextView(this);
                btnSetup.setText("Configure AI Provider");
                btnSetup.setTextSize(13f);
                btnSetup.setTypeface(Typeface.DEFAULT_BOLD);
                btnSetup.setTextColor(0xFFFFFFFF);
                btnSetup.setGravity(Gravity.CENTER);
                btnSetup.setPadding((int) (14 * d), (int) (10 * d), (int) (14 * d), (int) (10 * d));
                ThemeEngine.styleRoundedBox(btnSetup, p.primary, p.primary, btnRadius, 0);
                btnSetup.setOnClickListener(v -> openAiSettingsDialog(null));
                emptyCard.addView(btnSetup);
            } else {
                String[] suggestions = new String[]{
                        "List all nodes in my system",
                        "Read all sensors and their current values",
                        "Show elements on node 1"
                };
                for (String s : suggestions) {
                    TextView pill = new TextView(this);
                    pill.setText("→ " + s);
                    pill.setTextSize(12.5f);
                    pill.setTextColor(p.primary);
                    pill.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
                    LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    pLp.topMargin = (int) (6 * d);
                    pill.setLayoutParams(pLp);
                    ThemeEngine.styleRoundedBox(pill, p.bgInput, p.border, btnRadius, 2);
                    pill.setOnClickListener(v -> sendUserMessage(s));
                    emptyCard.addView(pill);
                }
            }

            chatList.addView(emptyCard);
            return;
        }

        for (AiAgentRunner.ChatTurn turn : chatHistory) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(turn.isUser ? Gravity.END : Gravity.START);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = (int) (10 * d);
            row.setLayoutParams(rowLp);

            LinearLayout bubble = new LinearLayout(this);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (turn.isUser) {
                bLp.leftMargin = (int) (48 * d);
                ThemeEngine.styleRoundedBox(bubble, p.primary, p.primary, cardRadius, 0);
            } else {
                bLp.rightMargin = (int) (32 * d);
                ThemeEngine.styleRoundedBox(bubble, p.bgCard, p.border, cardRadius, 2);
            }
            bubble.setLayoutParams(bLp);

            TextView tvMsg = new TextView(this);
            tvMsg.setText(turn.text);
            tvMsg.setTextSize(14f);
            tvMsg.setTextColor(turn.isUser ? 0xFFFFFFFF : p.textMain);
            tvMsg.setTextIsSelectable(true);
            bubble.addView(tvMsg);

            if (!turn.isUser && turn.steps != null && !turn.steps.isEmpty()) {
                TextView tvSteps = new TextView(this);
                int count = turn.steps.size();
                tvSteps.setText("⚙ Executed " + count + (count == 1 ? " AU command" : " AU commands") + " · Tap to inspect");
                tvSteps.setTextSize(11.5f);
                tvSteps.setTypeface(Typeface.MONOSPACE);
                tvSteps.setTextColor(p.cyan);
                tvSteps.setPadding(0, (int) (8 * d), 0, 0);
                tvSteps.setOnClickListener(v -> showToolStepsDialog(turn.steps));
                bubble.addView(tvSteps);
            }

            row.addView(bubble);
            chatList.addView(row);
        }

        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void showToolStepsDialog(List<AiAgentRunner.ToolStep> steps) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < steps.size(); i++) {
            AiAgentRunner.ToolStep st = steps.get(i);
            sb.append("#").append(i + 1).append(" $ ").append(st.command);
            if (!st.allowed) sb.append(" [DENIED]");
            sb.append("\n").append(st.output).append("\n\n");
        }
        new AlertDialog.Builder(this)
                .setTitle("AU Commands Executed")
                .setMessage(sb.toString().trim())
                .setPositiveButton("Close", null)
                .show();
    }

    private void sendUserMessage(String text) {
        AiConfigStore.AiProfile active = aiStore.getActiveProfile();
        if (active == null || !active.isReady()) {
            Toast.makeText(this, "Please configure an AI provider first.", Toast.LENGTH_SHORT).show();
            openAiSettingsDialog(null);
            return;
        }
        if (!requestInFlight.compareAndSet(false, true)) {
            return;
        }

        final List<AiAgentRunner.ChatTurn> snapshotHistory = new ArrayList<>(chatHistory);
        chatHistory.add(new AiAgentRunner.ChatTurn(true, text, null));
        currentCancelFlag = new AtomicBoolean(false);
        final AtomicBoolean cancelRef = currentCancelFlag;

        tvLiveStatus.setText("Thinking…");
        tvLiveStatus.setVisibility(View.VISIBLE);
        applyNativeTheme();

        final String serverUrl = session.getBaseUrl();
        final String serverToken = session.getToken();
        final boolean confirmWrites = aiStore.isConfirmWrites();

        bgExecutor.submit(() -> {
            try {
                AiAgentRunner runner = new AiAgentRunner(this, serverUrl, serverToken, confirmWrites);
                AiAgentRunner.RunResult result = runner.run(active, snapshotHistory, text, cancelRef, new AiAgentRunner.AgentCallback() {
                    @Override
                    public void onProgress(String statusText) {
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                tvLiveStatus.setText(statusText);
                            }
                        });
                    }

                    @Override
                    public boolean confirmWriteCommand(String command) {
                        final boolean[] approved = {false};
                        final CountDownLatch latch = new CountDownLatch(1);
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed() || cancelRef.get()) {
                                latch.countDown();
                                return;
                            }
                            new AlertDialog.Builder(AiAssistantActivity.this)
                                    .setTitle("Confirm AU Command")
                                    .setMessage("The AI wants to execute a modifying command on Forge Node:\n\n" + command + "\n\nAllow this change?")
                                    .setCancelable(false)
                                    .setPositiveButton("Allow", (d, w) -> {
                                        approved[0] = true;
                                        latch.countDown();
                                    })
                                    .setNegativeButton("Deny", (d, w) -> {
                                        approved[0] = false;
                                        latch.countDown();
                                    })
                                    .show();
                        });
                        try {
                            latch.await();
                        } catch (InterruptedException ignored) {
                        }
                        return approved[0];
                    }
                });

                runOnUiThread(() -> {
                    requestInFlight.set(false);
                    tvLiveStatus.setVisibility(View.GONE);
                    chatHistory.add(new AiAgentRunner.ChatTurn(false, result.replyText, result.steps));
                    applyNativeTheme();
                    if (aiStore.isSpeakReplies() && ttsReady && tts != null) {
                        tts.speak(result.replyText, TextToSpeech.QUEUE_FLUSH, null, "fn_ai_reply");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    requestInFlight.set(false);
                    tvLiveStatus.setVisibility(View.GONE);
                    String err = e.getMessage() != null ? e.getMessage() : e.toString();
                    chatHistory.add(new AiAgentRunner.ChatTurn(false, "Error: " + err, null));
                    applyNativeTheme();
                });
            }
        });
    }

    // --- Voice Input ---

    private void onMicClicked() {
        if (requestInFlight.get()) return;
        if (isListening) {
            stopVoiceListening();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
            return;
        }
        startVoiceListening();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceListening();
            } else {
                Toast.makeText(this, "Microphone permission is required for voice commands.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void startVoiceListening() {
        if (tts != null) tts.stop();

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            launchSpeechIntentFallback();
            return;
        }

        try {
            if (speechRecognizer != null) {
                speechRecognizer.destroy();
            }
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    isListening = true;
                    tvLiveStatus.setText("Listening… Speak your command");
                    tvLiveStatus.setVisibility(View.VISIBLE);
                    applyNativeTheme();
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                    isListening = false;
                    tvLiveStatus.setText("Processing speech…");
                    applyNativeTheme();
                }

                @Override
                public void onError(int error) {
                    isListening = false;
                    tvLiveStatus.setVisibility(View.GONE);
                    applyNativeTheme();
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        Toast.makeText(AiAssistantActivity.this, "Didn't catch that. Try again.", Toast.LENGTH_SHORT).show();
                    } else {
                        launchSpeechIntentFallback();
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    isListening = false;
                    tvLiveStatus.setVisibility(View.GONE);
                    applyNativeTheme();
                    ArrayList<String> matches = results != null ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (matches != null && !matches.isEmpty()) {
                        String spoken = matches.get(0).trim();
                        if (!spoken.isEmpty()) {
                            sendUserMessage(spoken);
                        }
                    }
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> partial = partialResults != null ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (partial != null && !partial.isEmpty()) {
                        tvLiveStatus.setText("Listening: " + partial.get(0));
                    }
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            isListening = false;
            launchSpeechIntentFallback();
        }
    }

    private void stopVoiceListening() {
        isListening = false;
        tvLiveStatus.setVisibility(View.GONE);
        if (speechRecognizer != null) {
            try {
                speechRecognizer.stopListening();
            } catch (Exception ignored) {
            }
        }
        applyNativeTheme();
    }

    private void launchSpeechIntentFallback() {
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Forge Node AI");
            startActivityForResult(intent, REQ_SPEECH_INTENT);
        } catch (Exception e) {
            Toast.makeText(this, "Speech recognition is not available on this device.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SPEECH_INTENT && resultCode == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                String spoken = results.get(0).trim();
                if (!spoken.isEmpty()) {
                    sendUserMessage(spoken);
                }
            }
        }
    }

    // --- AI Provider Settings Dialog ---

    private void openAiSettingsDialog(AiConfigStore.AiProfile editingProfile) {
        float d = getResources().getDisplayMetrics().density;
        List<AiConfigStore.AiProfile> saved = aiStore.getProfiles();
        AiConfigStore.AiProfile current = editingProfile != null
                ? editingProfile
                : (aiStore.getActiveProfile() != null ? aiStore.getActiveProfile() : new AiConfigStore.AiProfile());
        final boolean isExisting = (editingProfile != null) || (aiStore.getActiveProfile() != null);

        ScrollView scroll = new ScrollView(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding((int) (18 * d), (int) (12 * d), (int) (18 * d), (int) (8 * d));

        if (!saved.isEmpty()) {
            ThemeEngine.Palette dlgPalette = ThemeEngine.getPalette(session.getColorTheme());
            float dlgBtnRadius = ThemeEngine.getCornerRadiusDp(session.getUiStyle(), true);
            container.addView(makeDlgLabel("Saved AI Configurations (tap to switch)", d));
            for (AiConfigStore.AiProfile p : saved) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = (int) (6 * d);
                row.setLayoutParams(rLp);

                boolean isActive = p.id.equals(current.id);
                ThemeEngine.styleRoundedBox(row, isActive ? dlgPalette.bgHover : dlgPalette.bgInput,
                        isActive ? dlgPalette.primary : dlgPalette.border, dlgBtnRadius, 2);

                TextView tv = new TextView(this);
                tv.setText((isActive ? "★ " : "") + p.name + " (" + p.model + ")");
                tv.setTextSize(12.5f);
                tv.setTextColor(dlgPalette.textMain);
                tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(tv);

                ImageView btnDel = ThemeEngine.makePapirusIconView(this, R.drawable.ic_papirus_trash, "Delete AI Profile", 28, 4);
                row.addView(btnDel);

                container.addView(row);

                // Click handlers attached after dialog creation below
                row.setTag(p);
                btnDel.setTag(p);
            }
        }

        container.addView(makeDlgLabel("Provider", d));
        Spinner spProvider = new Spinner(this);
        AiConfigStore.ProviderType[] providers = AiConfigStore.ProviderType.values();
        String[] provLabels = new String[providers.length];
        int selectedProvIdx = 0;
        for (int i = 0; i < providers.length; i++) {
            provLabels[i] = providers[i].displayName;
            if (providers[i] == current.provider) {
                selectedProvIdx = i;
            }
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, provLabels);
        spProvider.setAdapter(adapter);
        spProvider.setSelection(selectedProvIdx);
        container.addView(spProvider);

        container.addView(makeDlgLabel("Configuration Name", d));
        EditText inpName = makeDlgInput("e.g. Home Gemini / Local LM Studio", InputType.TYPE_CLASS_TEXT, d);
        inpName.setText(current.name);
        container.addView(inpName);

        container.addView(makeDlgLabel("API Base URL", d));
        EditText inpUrl = makeDlgInput(current.provider.defaultBaseUrl, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, d);
        inpUrl.setText(current.baseUrl);
        container.addView(inpUrl);

        container.addView(makeDlgLabel("API Key (optional for LM Studio)", d));
        EditText inpKey = makeDlgInput("Paste API key", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, d);
        inpKey.setText(current.apiKey);
        container.addView(inpKey);

        CheckBox chkShowKey = new CheckBox(this);
        chkShowKey.setText("Show API key");
        chkShowKey.setTextSize(12f);
        chkShowKey.setOnCheckedChangeListener((btn, checked) -> {
            int sel = inpKey.getSelectionEnd();
            inpKey.setInputType(checked
                    ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                    : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
            if (sel >= 0 && sel <= inpKey.getText().length()) {
                inpKey.setSelection(sel);
            }
        });
        container.addView(chkShowKey);

        container.addView(makeDlgLabel("Model", d));
        LinearLayout modelRow = new LinearLayout(this);
        modelRow.setOrientation(LinearLayout.HORIZONTAL);
        modelRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText inpModel = makeDlgInput(current.provider.defaultModel, InputType.TYPE_CLASS_TEXT, d);
        inpModel.setText(current.model);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mLp.rightMargin = (int) (8 * d);
        inpModel.setLayoutParams(mLp);
        modelRow.addView(inpModel);

        TextView btnFetchModels = new TextView(this);
        btnFetchModels.setText("Fetch");
        btnFetchModels.setTextSize(12f);
        btnFetchModels.setTypeface(Typeface.DEFAULT_BOLD);
        btnFetchModels.setTextColor(0xFFFFFFFF);
        btnFetchModels.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        ThemeEngine.styleRoundedBox(btnFetchModels, 0xFF2F81F7, 0xFF2F81F7, 8f, 0);
        modelRow.addView(btnFetchModels);
        container.addView(modelRow);

        CheckBox chkConfirmWrites = new CheckBox(this);
        chkConfirmWrites.setText("Ask confirmation before write/modify commands");
        chkConfirmWrites.setChecked(aiStore.isConfirmWrites());
        chkConfirmWrites.setTextSize(12.5f);
        LinearLayout.LayoutParams cwLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cwLp.topMargin = (int) (10 * d);
        chkConfirmWrites.setLayoutParams(cwLp);
        container.addView(chkConfirmWrites);

        final int[] lastSelectedProv = {selectedProvIdx};
        spProvider.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos == lastSelectedProv[0]) return;
                AiConfigStore.ProviderType prevPt = providers[lastSelectedProv[0]];
                AiConfigStore.ProviderType nextPt = providers[pos];
                lastSelectedProv[0] = pos;

                String curName = inpName.getText().toString().trim();
                if (curName.isEmpty() || curName.equals(prevPt.displayName)) {
                    inpName.setText(nextPt.displayName);
                }
                String curUrl = inpUrl.getText().toString().trim();
                if (curUrl.isEmpty() || curUrl.equals(prevPt.defaultBaseUrl)) {
                    inpUrl.setText(nextPt.defaultBaseUrl);
                }
                String curModel = inpModel.getText().toString().trim();
                if (curModel.isEmpty() || curModel.equals(prevPt.defaultModel)) {
                    inpModel.setText(nextPt.defaultModel);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        btnFetchModels.setOnClickListener(v -> {
            AiConfigStore.ProviderType pt = providers[spProvider.getSelectedItemPosition()];
            AiConfigStore.AiProfile probe = new AiConfigStore.AiProfile(
                    "",
                    inpName.getText().toString(),
                    pt,
                    inpUrl.getText().toString(),
                    inpKey.getText().toString(),
                    inpModel.getText().toString()
            );
            btnFetchModels.setEnabled(false);
            btnFetchModels.setText("…");
            bgExecutor.submit(() -> {
                try {
                    List<String> models = AiClient.fetchAvailableModels(probe);
                    runOnUiThread(() -> {
                        btnFetchModels.setEnabled(true);
                        btnFetchModels.setText("Fetch");
                        if (models.isEmpty()) {
                            Toast.makeText(this, "No models returned by endpoint.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String[] arr = models.toArray(new String[0]);
                        new AlertDialog.Builder(this)
                                .setTitle("Select Model")
                                .setItems(arr, (d2, w) -> inpModel.setText(arr[w]))
                                .setNegativeButton("Cancel", null)
                                .show();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        btnFetchModels.setEnabled(true);
                        btnFetchModels.setText("Fetch");
                        Toast.makeText(this, "Fetch failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                }
            });
        });

        scroll.addView(container);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("AI Provider Settings")
                .setView(scroll)
                .setPositiveButton("Save & Use", null)
                .setNegativeButton("Cancel", null);
        if (isExisting) {
            builder.setNeutralButton("Save as New", null);
        }

        AlertDialog dlg = builder.create();

        // Bind saved profile row clicks now that dlg exists
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child instanceof LinearLayout row && row.getTag() instanceof AiConfigStore.AiProfile prof) {
                row.setOnClickListener(v -> {
                    aiStore.setActiveProfileId(prof.id);
                    dlg.dismiss();
                    refreshProviderChip();
                    renderChatMessages();
                    openAiSettingsDialog(prof);
                });
                View delChild = row.getChildCount() > 1 ? row.getChildAt(1) : null;
                if (delChild != null) {
                    delChild.setOnClickListener(v -> {
                        aiStore.deleteProfile(prof.id);
                        dlg.dismiss();
                        refreshProviderChip();
                        renderChatMessages();
                        openAiSettingsDialog(null);
                    });
                }
            }
        }

        dlg.setOnShowListener(dIf -> {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v ->
                    saveProviderFromDialog(dlg, providers, spProvider, inpName, inpUrl, inpKey, inpModel, chkConfirmWrites, isExisting ? current.id : ""));
            View neutralBtn = dlg.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (neutralBtn != null) {
                neutralBtn.setOnClickListener(v ->
                        saveProviderFromDialog(dlg, providers, spProvider, inpName, inpUrl, inpKey, inpModel, chkConfirmWrites, ""));
            }
        });

        dlg.show();
    }

    private void saveProviderFromDialog(
            AlertDialog dlg,
            AiConfigStore.ProviderType[] providers,
            Spinner spProvider,
            EditText inpName,
            EditText inpUrl,
            EditText inpKey,
            EditText inpModel,
            CheckBox chkConfirmWrites,
            String idToUse) {
        AiConfigStore.ProviderType pt = providers[spProvider.getSelectedItemPosition()];
        String baseUrl = inpUrl.getText().toString().trim();
        String apiKey = inpKey.getText().toString().trim();
        String model = inpModel.getText().toString().trim();
        String profName = inpName.getText().toString().trim();

        if (baseUrl.isEmpty() || model.isEmpty()) {
            Toast.makeText(this, "API Base URL and Model are required.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (pt.requiresApiKey && apiKey.isEmpty()) {
            Toast.makeText(this, "API Key is required for " + pt.displayName + ".", Toast.LENGTH_SHORT).show();
            return;
        }

        AiConfigStore.AiProfile savedProf = new AiConfigStore.AiProfile(
                idToUse, profName, pt, baseUrl, apiKey, model);
        aiStore.saveProfile(savedProf);
        aiStore.setConfirmWrites(chkConfirmWrites.isChecked());
        dlg.dismiss();
        refreshProviderChip();
        renderChatMessages();
        Toast.makeText(this, "AI Provider saved: " + savedProf.name, Toast.LENGTH_SHORT).show();
    }

    private TextView makeDlgLabel(String text, float d) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, (int) (10 * d), 0, (int) (4 * d));
        return tv;
    }

    private EditText makeDlgInput(String hint, int inputType, float d) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setTextSize(13.5f);
        et.setSingleLine(true);
        et.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
        return et;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        currentCancelFlag.set(true);
        if (speechRecognizer != null) {
            try {
                speechRecognizer.destroy();
            } catch (Exception ignored) {
            }
        }
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {
            }
        }
    }
}
