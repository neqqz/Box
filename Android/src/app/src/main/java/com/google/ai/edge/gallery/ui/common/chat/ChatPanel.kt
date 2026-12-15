/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.ai.edge.gallery.ui.common.chat

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import androidx.camera.core.CameraSelector
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.AudioAnimation
import com.google.ai.edge.gallery.ui.common.ErrorDialog
import com.google.ai.edge.gallery.ui.common.FloatingBanner
import com.google.ai.edge.gallery.ui.common.RotationalLoader
import com.google.ai.edge.gallery.ui.modelmanager.ModelInitializationStatusType
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.theme.PressStart2PFontFamily
import com.google.ai.edge.gallery.ui.theme.customColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Composable function for the main chat panel, displaying messages and handling user input. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatPanel(
  modelManagerViewModel: ModelManagerViewModel,
  task: Task,
  selectedModel: Model,
  viewModel: ChatViewModel,
  innerPadding: PaddingValues,
  onSendMessage: (Model, List<ChatMessage>) -> Unit,
  onRunAgainClicked: (Model, ChatMessage) -> Unit,
  onBenchmarkClicked: (Model, ChatMessage, warmUpIterations: Int, benchmarkIterations: Int) -> Unit,
  navigateUp: () -> Unit,
  modifier: Modifier = Modifier,
  onStreamImageMessage: (Model, ChatMessageImage) -> Unit = { _, _ -> },
  onStreamEnd: (Int) -> Unit = {},
  onStopButtonClicked: () -> Unit = {},
  onSkillClicked: () -> Unit = {},
  onMcpClicked: (() -> Unit)? = null,
  onImageSelected: (bitmaps: List<Bitmap>, selectedBitmapIndex: Int) -> Unit = { _, _ -> },
  showStopButtonInInputWhenInProgress: Boolean = false,
  showImagePicker: Boolean = false,
  showAudioPicker: Boolean = false,
  emptyStateComposable: @Composable (Model) -> Unit = {},
  aboveInputComposable: @Composable (Model) -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsState()
  val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()
  val messages = uiState.messagesByModel[selectedModel.name] ?: listOf()
  val streamingMessage = uiState.streamingMessagesByModel[selectedModel.name]
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val clipboardManager = LocalClipboardManager.current
  val haptic = LocalHapticFeedback.current
  val chatContext = androidx.compose.ui.platform.LocalContext.current
  val chatView = androidx.compose.ui.platform.LocalView.current
  val chatPrefs = remember { chatContext.getSharedPreferences("box_settings", android.content.Context.MODE_PRIVATE) }
  androidx.compose.runtime.DisposableEffect(Unit) {
    val keepOn = chatPrefs.getBoolean("keep_screen_on", false)
    if (keepOn) chatView.keepScreenOn = true
    onDispose { if (keepOn) chatView.keepScreenOn = false }
  }
  val imageCountToLastConfigChange =
    remember(messages) {
      var imageCount = 0
      for (message in messages.reversed()) {
        if (message is ChatMessageConfigValuesChange) {
          break
        }
        if (message is ChatMessageImage) {
          imageCount += message.bitmaps.size
        }
      }
      imageCount
    }

  var curMessage by remember { mutableStateOf("") } // Correct state
  val focusManager = LocalFocusManager.current

  // Remember the LazyListState to control scrolling
  val listState = rememberLazyListState()
  val density = LocalDensity.current
  var showBenchmarkConfigsDialog by remember { mutableStateOf(false) }
  val benchmarkMessage: MutableState<ChatMessage?> = remember { mutableStateOf(null) }

  var showErrorDialog by remember { mutableStateOf(false) }

  var showAudioRecorder by remember { mutableStateOf(false) }
  var curAmplitude by remember { mutableIntStateOf(0) }
  var pickedImagesCount by remember { mutableIntStateOf(0) }
  var pickedAudioClipsCount by remember { mutableIntStateOf(0) }

  val context = androidx.compose.ui.platform.LocalContext.current
  val scope = rememberCoroutineScope()
  var liveCameraActive by remember { mutableStateOf(false) }
  var latestCameraFrame by remember { mutableStateOf<Bitmap?>(null) }
  var voiceInputActive by remember { mutableStateOf(false) }

  LaunchedEffect(selectedModel.llmSupportImage) {
    if (!selectedModel.llmSupportImage) {
      liveCameraActive = false
      latestCameraFrame = null
    }
  }

  LaunchedEffect(liveCameraActive, voiceInputActive) {
    if (liveCameraActive && !voiceInputActive) {
      while (liveCameraActive && !voiceInputActive) {
        if (!uiState.inProgress) {
          val frame = latestCameraFrame
          if (frame != null) {
            onSendMessage(
              selectedModel,
              listOf(
                ChatMessageImage(
                  bitmaps = listOf(frame),
                  imageBitMaps = listOf(frame.asImageBitmap()),
                  side = ChatSide.USER,
                ),
                ChatMessageText(
                  content = "Describe what you see briefly.",
                  side = ChatSide.USER,
                ),
              ),
            )
            delay(3500)
          } else {
            delay(400)
          }
        } else {
          delay(400)
        }
      }
    }
  }

  var boxTtsJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
  var activeAudioTrack by remember { mutableStateOf<AudioTrack?>(null) }
  val stopBoxTts: () -> Unit = {
    boxTtsJob?.cancel()
    boxTtsJob = null
    try {
      activeAudioTrack?.stop()
      activeAudioTrack?.release()
    } catch (_: Throwable) {}
    activeAudioTrack = null
  }

  var ttsReady by remember { mutableStateOf(false) }
  val tts = remember {
    var instance: TextToSpeech? = null
    instance = TextToSpeech(context.applicationContext) { status ->
      ttsReady = status == TextToSpeech.SUCCESS
    }
    instance
  }
  DisposableEffect(tts, chatPrefs) {
    val listener =
      android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == "voice_reply_enabled" && !prefs.getBoolean("voice_reply_enabled", false)) {
          tts?.stop()
          stopBoxTts()
        }
      }
    chatPrefs.registerOnSharedPreferenceChangeListener(listener)
    onDispose {
      chatPrefs.unregisterOnSharedPreferenceChangeListener(listener)
      tts?.stop()
      tts?.shutdown()
      stopBoxTts()
    }
  }
  var prevInProgress by remember { mutableStateOf(false) }
  var spokenLength by remember { mutableIntStateOf(0) }
  LaunchedEffect(uiState.inProgress, messages.lastOrNull()) {
    val prefs = context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    val voiceReply = prefs.getBoolean("voice_reply_enabled", false)
    val inAppTtsOnly = prefs.getBoolean("in_app_tts_only", false)
    val realtimeVoice = prefs.getBoolean("voice_reply_realtime", false)

    if (uiState.inProgress && !prevInProgress) {
      spokenLength = 0
    }
    val finished = prevInProgress && !uiState.inProgress
    prevInProgress = uiState.inProgress

    if (!voiceReply) {
      if (finished) spokenLength = 0
      return@LaunchedEffect
    }

    val boxTtsEngine = modelManagerViewModel.getTaskById("tts")
      ?.models
      ?.firstOrNull { it.instance is com.google.ai.edge.gallery.engine.BoxTtsEngine }
      ?.instance as? com.google.ai.edge.gallery.engine.BoxTtsEngine

    if ((boxTtsEngine == null && (!ttsReady || inAppTtsOnly))) {
      if (finished) spokenLength = 0
      return@LaunchedEffect
    }

    val replyText = (messages.lastOrNull() as? ChatMessageText)
      ?.takeIf { it.side == ChatSide.AGENT }
      ?.content
      ?.trim()
      .orEmpty()

    if (boxTtsEngine != null) {
      if (finished && replyText.isNotEmpty()) {
        stopBoxTts()
        boxTtsJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
          val samples = boxTtsEngine.synthesize(replyText) ?: return@launch
          if (samples.isEmpty()) return@launch
          val pcm = ShortArray(samples.size) { i ->
            (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
          }
          val minBuf = AudioTrack.getMinBufferSize(
            boxTtsEngine.sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
          ).coerceAtLeast(pcm.size * 2)
          val track = AudioTrack.Builder()
            .setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            )
            .setAudioFormat(
              AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(boxTtsEngine.sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
          activeAudioTrack = track
          track.write(pcm, 0, pcm.size)
          track.play()
        }
        spokenLength = 0
      }
      return@LaunchedEffect
    }

    if (realtimeVoice && uiState.inProgress && replyText.length > spokenLength) {
      val remaining = replyText.substring(spokenLength)
      val sentenceEnd = remaining.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'))
      if (sentenceEnd >= 0) {
        val chunk = remaining.substring(0, sentenceEnd + 1).trim()
        if (chunk.isNotEmpty()) {
          val mode = if (spokenLength == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
          tts?.speak(chunk, mode, null, "box_chat_rt_${System.currentTimeMillis()}")
        }
        spokenLength += sentenceEnd + 1
      }
    } else if (finished && replyText.isNotEmpty()) {
      val tail = if (realtimeVoice && spokenLength > 0 && spokenLength < replyText.length) {
        replyText.substring(spokenLength).trim()
      } else if (!realtimeVoice || spokenLength == 0) {
        replyText
      } else {
        ""
      }
      if (tail.isNotEmpty()) {
        val mode = if (realtimeVoice && spokenLength > 0) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        tts?.speak(tail, mode, null, "box_chat_${System.currentTimeMillis()}")
      }
      spokenLength = 0
    }
  }

  var showImageLimitBanner by remember { mutableStateOf(false) }

  LaunchedEffect(showImageLimitBanner) {
    if (showImageLimitBanner) {
      delay(3000) // 3 seconds
      showImageLimitBanner = false
    }
  }

  // Keep track of the last message and last message content.
  val lastMessage: MutableState<ChatMessage?> = remember { mutableStateOf(null) }
  val lastMessageContent: MutableState<String> = remember { mutableStateOf("") }
  if (messages.isNotEmpty()) {
    val tmpLastMessage = messages.last()
    lastMessage.value = tmpLastMessage
    if (tmpLastMessage is ChatMessageText) {
      lastMessageContent.value = tmpLastMessage.content
    }
  }

  // Scroll to bottom when IME is toggled.
  LaunchedEffect(WindowInsets.ime.getBottom(density)) {
    scrollToBottom(listState = listState, animate = true)
  }

  // Auto-scroll to bottom when a new message is added or message type changes.
  LaunchedEffect(messages.size, lastMessage.value?.type) {
    if (messages.isNotEmpty()) {
      scrollToBottom(listState = listState, animate = true)
    }
  }

  // Scroll to keep up with streaming, ONLY if we are already at the bottom and user is not scrolling.
  LaunchedEffect(lastMessage.value, lastMessageContent.value, lastMessage.value?.latencyMs) {
    if (messages.isNotEmpty() && !listState.isScrollInProgress) {
      val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()
      if (lastVisibleItem != null) {
        val canScroll =
          lastVisibleItem.index == messages.size - 1 &&
            lastVisibleItem.offset + lastVisibleItem.size - listState.layoutInfo.viewportEndOffset <
              120
        if (canScroll) {
          // Use instant scrollToItem during token streaming so repeated animateScrollToItem
          // calls don't cancel each other mid-animation and cause jerky scrolling.
          scrollToBottom(listState = listState, animate = false)
        }
      }
    }
  }

  val nestedScrollConnection = remember {
    object : NestedScrollConnection {
      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Clear focus only on intentional user downward drag, not on every layout/programmatic scroll frame.
        if (source == NestedScrollSource.UserInput && available.y > 12f) {
          focusManager.clearFocus()
        }
        return Offset.Zero
      }
    }
  }

  val modelInitializationStatus = modelManagerUiState.modelInitializationStatus[selectedModel.name]

  LaunchedEffect(modelInitializationStatus) {
    showErrorDialog = modelInitializationStatus?.status == ModelInitializationStatusType.ERROR
  }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
    // Audio record animation.
    AnimatedVisibility(
      showAudioRecorder,
      enter =
        slideInVertically(
          animationSpec =
            spring(
              stiffness = Spring.StiffnessLow,
              visibilityThreshold = IntOffset.VisibilityThreshold,
            )
        ) {
          it
        } + fadeIn(animationSpec = spring(stiffness = Spring.StiffnessLow)),
      exit = fadeOut(),
      modifier = Modifier.graphicsLayer { alpha = 0.8f },
    ) {
      AudioAnimation(bgColor = MaterialTheme.colorScheme.surface, amplitude = curAmplitude)
    }

    Column(
      modifier = modifier.padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()
    ) {
      Box(contentAlignment = Alignment.BottomCenter, modifier = Modifier.weight(1f)) {
        val cdChatPanel = stringResource(R.string.cd_chat_panel)
        LazyColumn(
          modifier =
            Modifier.fillMaxSize().nestedScroll(nestedScrollConnection).semantics {
              contentDescription = cdChatPanel
            },
          state = listState,
          verticalArrangement = Arrangement.Top,
        ) {
          itemsIndexed(
            items = messages,
            key = { index, message -> "${index}_${message.side}_${message.type}" },
          ) { index, message ->
            val imageHistoryCurIndex = remember { mutableIntStateOf(0) }
            var showCopyButton by remember { mutableStateOf(false) }
            var hAlign: Alignment.Horizontal = Alignment.End
            var backgroundColor: Color = MaterialTheme.customColors.userBubbleBgColor
            var hardCornerAtLeftOrRight = false
            var extraPaddingStart = 48.dp
            var extraPaddingEnd = 0.dp
            if (message.side == ChatSide.AGENT) {
              hAlign = Alignment.Start
              backgroundColor = MaterialTheme.customColors.agentBubbleBgColor
              hardCornerAtLeftOrRight = true
              extraPaddingStart = 0.dp
              if (
                message.type !== ChatMessageType.LOADING &&
                  message.type !== ChatMessageType.WEBVIEW &&
                  message.type !== ChatMessageType.COLLAPSABLE_PROGRESS_PANEL
              ) {
                extraPaddingEnd = 48.dp
              }
            } else if (message.side == ChatSide.SYSTEM) {
              extraPaddingStart = 24.dp
              extraPaddingEnd = 24.dp
              if (message.type == ChatMessageType.PROMPT_TEMPLATES) {
                extraPaddingStart = 12.dp
                extraPaddingEnd = 12.dp
              }
            }
            if (message.type == ChatMessageType.IMAGE) {
              backgroundColor = Color.Transparent
            }
            val bubbleBorderRadius = dimensionResource(R.dimen.chat_bubble_corner_radius)

            Column(
              modifier =
                Modifier.fillMaxWidth()
                  .padding(
                    start = 12.dp + extraPaddingStart,
                    end = 12.dp + extraPaddingEnd,
                    top = 6.dp,
                    bottom = 6.dp,
                  ),
              horizontalAlignment = hAlign,
            ) messageColumn@{
              // Sender row.
              var agentName = stringResource(task.agentNameRes)
              if (message.accelerator.isNotEmpty()) {
                agentName = "$agentName on ${message.accelerator}"
              }
              if (!message.hideSenderLabel) {
                MessageSender(
                  message = message,
                  agentName = agentName,
                  imageHistoryCurIndex = imageHistoryCurIndex.intValue,
                )
              }

              // Message body.
              when (message) {
                // Loading.
                is ChatMessageLoading -> MessageBodyLoading(message = message)

                // Info.
                is ChatMessageInfo -> MessageBodyInfo(message = message)

                // Warning
                is ChatMessageWarning -> MessageBodyWarning(message = message)

                // Error
                is ChatMessageError -> MessageBodyError(message = message)

                // Config values change.
                is ChatMessageConfigValuesChange -> MessageBodyConfigUpdate(message = message)

                // Prompt templates.
                is ChatMessagePromptTemplates ->
                  MessageBodyPromptTemplates(
                    message = message,
                    task = task,
                    onPromptClicked = { template ->
                      onSendMessage(
                        selectedModel,
                        listOf(ChatMessageText(content = template.prompt, side = ChatSide.USER)),
                      )
                    },
                  )

                // Non-system messages.
                else -> {
                  // The bubble shape around the message body.
                  var messageBubbleModifier: Modifier = Modifier
                  if (!message.disableBubbleShape) {
                    // Use a rounded rectangle clip for multi-image image message.
                    if (message is ChatMessageImage && message.bitmaps.size > 1) {
                      messageBubbleModifier = messageBubbleModifier.clip(RoundedCornerShape(6.dp))
                    }
                    // For other messages, use a bubble shape to clip.
                    else {
                      messageBubbleModifier =
                        messageBubbleModifier.clip(
                          MessageBubbleShape(
                            radius = bubbleBorderRadius,
                            hardCornerAtLeftOrRight = hardCornerAtLeftOrRight,
                          )
                        )
                    }
                    messageBubbleModifier = messageBubbleModifier.background(backgroundColor)
                  }
                  if (message is ChatMessageText && message.side == ChatSide.AGENT) {
                    messageBubbleModifier = messageBubbleModifier.combinedClickable(
                      onClick = { showCopyButton = false },
                      onLongClick = {
                        showCopyButton = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                      },
                    )
                  }
                  Box(modifier = messageBubbleModifier) {
                    when (message) {
                      // Text
                      is ChatMessageText ->
                        MessageBodyText(message = message, inProgress = uiState.inProgress)

                      // Image
                      is ChatMessageImage -> {
                        MessageBodyImage(message = message, onImageClicked = onImageSelected)
                      }

                      // Image with history (for image gen)
                      is ChatMessageImageWithHistory ->
                        MessageBodyImageWithHistory(
                          message = message,
                          imageHistoryCurIndex = imageHistoryCurIndex,
                        )

                      // Audio clip.
                      is ChatMessageAudioClip -> MessageBodyAudioClip(message = message)

                      // Classification result
                      is ChatMessageClassification ->
                        MessageBodyClassification(
                          message = message,
                          modifier =
                            Modifier.width(message.maxBarWidth ?: CLASSIFICATION_BAR_MAX_WIDTH),
                        )

                      // Benchmark result.
                      is ChatMessageBenchmarkResult -> MessageBodyBenchmark(message = message)

                      // Benchmark LLM result.
                      is ChatMessageBenchmarkLlmResult ->
                        MessageBodyBenchmarkLlm(
                          message = message,
                          modifier = Modifier.wrapContentWidth(),
                        )

                      // Webview.
                      is ChatMessageWebView -> MessageBodyWebview(message = message)

                      // Collapsable progress panel.
                      is ChatMessageCollapsableProgressPanel ->
                        MessageBodyCollapsableProgressPanel(message = message)

                      // Thinking
                      is ChatMessageThinking ->
                        MessageBodyThinking(
                          thinkingText = message.content,
                          inProgress = message.inProgress,
                        )

                      else -> {}
                    }
                  }

                  if (message.side == ChatSide.AGENT) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      LatencyText(message = message)
                      if (message is ChatMessageText && message.content.isNotEmpty() && !uiState.inProgress && showCopyButton) {
                        MessageActionButton(
                          label = "Copy",
                          icon = Icons.Outlined.ContentCopy,
                          onClick = {
                            clipboardManager.setText(AnnotatedString(message.content))
                            showCopyButton = false
                            scope.launch { snackbarHostState.showSnackbar("Copied") }
                          },
                        )
                      }
                    }
                  } else if (message.side == ChatSide.USER) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      // Run again button.
                      if (selectedModel.showRunAgainButton) {
                        MessageActionButton(
                          label = stringResource(R.string.run_again),
                          icon = Icons.Rounded.Refresh,
                          onClick = { onRunAgainClicked(selectedModel, message) },
                          enabled = !uiState.inProgress,
                        )
                      }

                      // Benchmark button
                      if (selectedModel.showBenchmarkButton) {
                        MessageActionButton(
                          label = stringResource(R.string.run_benchmark),
                          icon = Icons.Outlined.Timer,
                          onClick = {
                            showBenchmarkConfigsDialog = true
                            benchmarkMessage.value = message
                          },
                          enabled = !uiState.inProgress,
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }

        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(vertical = 4.dp))

        // Show empty state.
        if (messages.isEmpty() && pickedImagesCount == 0 && pickedAudioClipsCount == 0) {
          emptyStateComposable(selectedModel)
        }
        // Loading screen when model is initialized for that first time.
        val isFirstInitializing =
          modelInitializationStatus?.status == ModelInitializationStatusType.INITIALIZING &&
            modelInitializationStatus.isFirstInitialization(selectedModel)
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          AnimatedVisibility(
            isFirstInitializing,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
          ) {
            Box(modifier = Modifier.background(MaterialTheme.colorScheme.surface).fillMaxSize()) {
              Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
              ) {
                InitializingDotsRow()
                InitializingPixelText(
                  text = "Initializing",
                  style =
                    MaterialTheme.typography.headlineLarge.copy(
                      fontSize = 24.sp,
                      fontWeight = FontWeight.Bold,
                      fontFamily = PressStart2PFontFamily,
                    ),
                )
              }
            }
          }
        }

        FloatingBanner(
          visible = showImageLimitBanner,
          text = stringResource(R.string.aicore_image_limit_message),
          modifier =
            Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }

      aboveInputComposable(selectedModel)

      if (liveCameraActive) {
        com.google.ai.edge.gallery.ui.common.LiveCameraView(
          onBitmap = { bitmap, imageProxy ->
            latestCameraFrame = bitmap
            imageProxy.close()
          },
          modifier = Modifier.fillMaxWidth().height(300.dp),
          preferredSize = 512,
          cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA,
        )
      }

      MessageInputText(
        task = task,
        modelManagerViewModel = modelManagerViewModel,
        curMessage = curMessage,
        inProgress = uiState.inProgress,
        isResettingSession = uiState.isResettingSession,
        modelPreparing = uiState.preparing,
        imageCount = imageCountToLastConfigChange,
        audioClipMessageCount = 0,
        modelInitializing =
          modelInitializationStatus?.status == ModelInitializationStatusType.INITIALIZING,
        textFieldPlaceHolderRes = task.textInputPlaceHolderRes,
        onValueChanged = { curMessage = it },
        onSendMessage = { msgs ->
          if (chatPrefs.getBoolean("haptic_on_send", false)) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          }
          val finalMessages =
            if (
              liveCameraActive &&
                latestCameraFrame != null &&
                msgs.none { it is ChatMessageImage }
            ) {
              val frame = latestCameraFrame!!
              listOf(
                ChatMessageImage(
                  bitmaps = listOf(frame),
                  imageBitMaps = listOf(frame.asImageBitmap()),
                  side = ChatSide.USER,
                )
              ) + msgs
            } else {
              msgs
            }
          onSendMessage(selectedModel, finalMessages)
          curMessage = ""
          // Hide software keyboard.
          focusManager.clearFocus()
        },
        onOpenPromptTemplatesClicked = {
          onSendMessage(
            selectedModel,
            listOf(
              ChatMessagePromptTemplates(
                templates = selectedModel.llmPromptTemplates,
                showMakeYourOwn = false,
              )
            ),
          )
        },
        onStopButtonClicked = onStopButtonClicked,
        onSetAudioRecorderVisible = { start ->
          showAudioRecorder = start
          if (!showAudioRecorder) {
            curAmplitude = 0
          }
        },
        onAmplitudeChanged = { curAmplitude = it },
        onSkillsClicked = onSkillClicked,
        onMcpClicked = onMcpClicked,
        onPickedImagesChanged = { pickedImagesCount = it.size },
        onPickedAudioClipsChanged = { pickedAudioClipsCount = it.size },
        showPromptTemplatesInMenu = false,
        showSkillsPicker = task.id === BuiltInTaskId.LLM_AGENT_CHAT,
        showImagePicker = selectedModel.llmSupportImage && showImagePicker,
        showAudioPicker = selectedModel.llmSupportAudio && showAudioPicker,
        showDocumentPicker = task.id == BuiltInTaskId.LLM_CHAT,
        showStopButtonWhenInProgress = showStopButtonInInputWhenInProgress,
        onImageLimitExceeded = { showImageLimitBanner = true },
        liveCameraActive = liveCameraActive,
        onLiveCameraToggle = {
          liveCameraActive = !liveCameraActive
          if (!liveCameraActive) {
            latestCameraFrame = null
          }
        },
        voiceInputActive = voiceInputActive,
        onVoiceInputActiveChanged = { voiceInputActive = it },
        onStopTts = {
          tts?.stop()
          stopBoxTts()
        },
      )
    }
  }

  // Error dialog.
  if (showErrorDialog) {
    ErrorDialog(
      error = modelInitializationStatus?.error ?: "",
      onDismiss = { showErrorDialog = false },
    )
  }

  // Benchmark config dialog.
  if (showBenchmarkConfigsDialog) {
    BenchmarkConfigDialog(
      onDismissed = { showBenchmarkConfigsDialog = false },
      messageToBenchmark = benchmarkMessage.value,
      onBenchmarkClicked = { message, warmUpIterations, benchmarkIterations ->
        onBenchmarkClicked(selectedModel, message, warmUpIterations, benchmarkIterations)
      },
    )
  }
}

private suspend fun scrollToBottom(listState: LazyListState, animate: Boolean = false) {
  val itemCount = listState.layoutInfo.totalItemsCount
  if (itemCount > 0) {
    if (animate) {
      listState.animateScrollToItem(itemCount - 1, scrollOffset = 1000000)
    } else {
      listState.scrollToItem(itemCount - 1, scrollOffset = 1000000)
    }
  }
}

@Composable
private fun InitializingDotsRow() {
  val baseColor = MaterialTheme.colorScheme.onSurface
  val palette =
    listOf(
      baseColor.copy(alpha = 0.95f),
      baseColor.copy(alpha = 0.55f),
      baseColor.copy(alpha = 0.30f),
    )
  val transition = rememberInfiniteTransition(label = "init_dots")
  val colorPhase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2200, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "init_dots_color",
    )

  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    repeat(4) { index ->
      val scale by
        transition.animateFloat(
          initialValue = 0.45f,
          targetValue = 1f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(
                durationMillis = 560,
                delayMillis = index * 130,
                easing = FastOutSlowInEasing,
              ),
              repeatMode = RepeatMode.Reverse,
            ),
          label = "init_dot_scale_$index",
        )
      val dotColor = cyclePaletteColor(palette, colorPhase + index * 0.12f)
      Box(
        modifier =
          Modifier.size(12.dp)
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
            }
            .clip(CircleShape)
            .background(dotColor)
      )
    }
  }
}

@Composable
private fun InitializingPixelText(text: String, style: TextStyle) {
  val baseColor = MaterialTheme.colorScheme.onSurface
  val palette =
    listOf(
      baseColor.copy(alpha = 0.95f),
      baseColor.copy(alpha = 0.65f),
      baseColor.copy(alpha = 0.40f),
    )
  val transition = rememberInfiniteTransition(label = "init_text")
  val phase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2200, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "init_text_color",
    )

  val annotated = buildAnnotatedString {
    text.forEachIndexed { index, ch ->
      withStyle(SpanStyle(color = cyclePaletteColor(palette, phase + index * 0.07f))) {
        append(ch)
      }
    }
  }

  Text(text = annotated, style = style, textAlign = TextAlign.Center)
}

private fun cyclePaletteColor(palette: List<Color>, rawPhase: Float): Color {
  val size = palette.size
  val normalized = ((rawPhase % 1f) + 1f) % 1f * size
  val idx = normalized.toInt()
  val fraction = normalized - idx
  return lerp(palette[idx % size], palette[(idx + 1) % size], fraction)
}
