package com.mohitt.camverz;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;

import org.json.JSONException;
import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.MediaStreamTrack;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpReceiver;
import org.webrtc.RtpTransceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoCapturer;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import de.hdodenhof.circleimageview.CircleImageView;
import io.socket.client.Socket;

public class ChatCallActivity extends BaseActivity {

    private static final String TAG = "ChatCallActivity";
    private static final int PERMISSION_REQ = 101;

    private RelativeLayout layoutOutgoing, layoutIncoming, layoutActive, controlsContainer;
    private FrameLayout localViewContainer;
    private SurfaceViewRenderer localView, remoteView;
    private LinearLayout topBar, bottomControls;
    private ImageView swapIndicator;
    
    private ImageButton btnMute, btnSwitchCamera, btnEndCallActive, btnEndCallOutgoing, 
                          btnRejectCall, btnAcceptCall, btnToggleVideo;
    private Button btnFollow;
    private TextView callTimerText;
    
    // UI - Incoming/Outgoing
    private CircleImageView incomingAvatar, outgoingAvatar, activeAvatar;
    private TextView incomingName, outgoingName, activeName, outgoingStatus, incomingType;

    private boolean isMuted = false, isVideoOff = false;
    private boolean isCameraSwitching = false;
    private boolean isVideoCall = true;
    private boolean isCaller = false;
    private boolean areControlsVisible = true;
    
    private String targetUserId, targetUserName, targetUserAvatar;
    private String currentUserId;
    private String roomName;

    private EglBase eglBase;
    private VideoCapturer videoCapturer;
    private PeerConnectionFactory factory;
    private PeerConnection peerConnection;
    private SurfaceTextureHelper surfaceTextureHelper;
    private VideoTrack localVideoTrack;
    private AudioTrack localAudioTrack;

    private Socket socket;
    
    private long callStartTime;
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final Handler autoHideHandler = new Handler(Looper.getMainLooper());
    private Runnable autoHideRunnable;
    
    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            long millis = System.currentTimeMillis() - callStartTime;
            int seconds = (int) (millis / 1000);
            int minutes = seconds / 60;
            seconds = seconds % 60;
            callTimerText.setText(String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds));
            timerHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat_call);

        // Extra protection for video call
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        currentUserId = FirebaseAuth.getInstance().getUid();
        socket = SocketManager.getInstance();

        targetUserId = getIntent().getStringExtra("targetUserId");
        targetUserName = getIntent().getStringExtra("targetUserName");
        targetUserAvatar = getIntent().getStringExtra("targetUserAvatar");
        isVideoCall = getIntent().getBooleanExtra("isVideoCall", true);
        isCaller = getIntent().getBooleanExtra("isCaller", false);
        
        if (currentUserId.compareTo(targetUserId) < 0) {
            roomName = currentUserId + "_" + targetUserId + "_chat";
        } else {
            roomName = targetUserId + "_" + currentUserId + "_chat";
        }

        initUI();
        setupSocketListeners();
        
        if (isCaller) {
            showOutgoingUI();
            checkPermissionsAndStart();
        } else {
            showIncomingUI();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void initUI() {
        layoutOutgoing = findViewById(R.id.layout_outgoing);
        layoutIncoming = findViewById(R.id.layout_incoming);
        layoutActive = findViewById(R.id.layout_active);
        controlsContainer = findViewById(R.id.controls_container);
        localViewContainer = findViewById(R.id.local_view_container);
        topBar = findViewById(R.id.top_bar);
        bottomControls = findViewById(R.id.bottom_controls);
        swapIndicator = findViewById(R.id.swap_indicator);
        
        localView = findViewById(R.id.local_view_renderer);
        remoteView = findViewById(R.id.remote_view_renderer);
        
        btnMute = findViewById(R.id.btn_mute);
        btnSwitchCamera = findViewById(R.id.btn_switch_camera);
        btnEndCallActive = findViewById(R.id.btn_end_call_active);
        btnToggleVideo = findViewById(R.id.btn_toggle_video);
        
        btnEndCallOutgoing = findViewById(R.id.btn_end_call_outgoing);
        btnRejectCall = findViewById(R.id.btn_reject_call);
        btnAcceptCall = findViewById(R.id.btn_accept_call);
        btnFollow = findViewById(R.id.btn_follow);
        
        incomingAvatar = findViewById(R.id.incoming_avatar);
        outgoingAvatar = findViewById(R.id.outgoing_avatar);
        activeAvatar = findViewById(R.id.active_avatar);
        
        incomingName = findViewById(R.id.incoming_name);
        incomingType = findViewById(R.id.incoming_type);
        outgoingName = findViewById(R.id.outgoing_name);
        activeName = findViewById(R.id.active_name);
        
        outgoingStatus = findViewById(R.id.outgoing_status);
        callTimerText = findViewById(R.id.call_timer);

        // Set User Data
        if (targetUserName != null) {
            incomingName.setText(targetUserName);
            outgoingName.setText(targetUserName);
            activeName.setText(targetUserName);
        }
        
        int placeholder = R.drawable.ic_user_placeholder;
        if (targetUserAvatar != null && !targetUserAvatar.isEmpty()) {
             try {
                 int resId = getResources().getIdentifier(targetUserAvatar, "drawable", getPackageName());
                 if (resId != 0) placeholder = resId;
             } catch (Exception e) {}
        }
        
        Glide.with(this).load(placeholder).into(incomingAvatar);
        Glide.with(this).load(placeholder).into(outgoingAvatar);
        Glide.with(this).load(placeholder).into(activeAvatar);

        // Click Listeners
        btnEndCallOutgoing.setOnClickListener(v -> endCall());
        btnRejectCall.setOnClickListener(v -> {
            emitCallRejected();
            endCall();
        });
        btnAcceptCall.setOnClickListener(v -> checkPermissionsAndStart());
        
        btnEndCallActive.setOnClickListener(v -> endCall());
        btnMute.setOnClickListener(v -> toggleMute());
        btnSwitchCamera.setOnClickListener(v -> switchCamera());
        btnToggleVideo.setOnClickListener(v -> toggleVideo());
        btnFollow.setOnClickListener(v -> Toast.makeText(this, "Follow Clicked", Toast.LENGTH_SHORT).show());

        // Tap on remote view or layout to toggle controls
        // Note: localView tap is handled by setupDraggableLocalView for swap functionality
        remoteView.setOnClickListener(v -> toggleControlsVisibility());
        layoutActive.setOnClickListener(v -> toggleControlsVisibility());
        
        setupDraggableLocalView();
        setupButtonAnimations();
        setupAutoHideControls();
        
        startPulseAnimation(outgoingAvatar);
        startPulseAnimation(incomingAvatar);
    }
    
    private void setupButtonAnimations() {
        View.OnTouchListener buttonAnimator = (v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.85f).scaleY(0.85f).alpha(0.8f).setDuration(150).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).alpha(1.0f).setDuration(150).start();
                    v.performClick();
                    break;
            }
            return true;
        };
        
        btnMute.setOnTouchListener(buttonAnimator);
        btnSwitchCamera.setOnTouchListener(buttonAnimator);
        btnEndCallActive.setOnTouchListener(buttonAnimator);
        btnToggleVideo.setOnTouchListener(buttonAnimator);
        btnAcceptCall.setOnTouchListener(buttonAnimator);
        btnRejectCall.setOnTouchListener(buttonAnimator);
        btnEndCallOutgoing.setOnTouchListener(buttonAnimator);
    }
    
    private void setupAutoHideControls() {
        autoHideRunnable = () -> {
            if (areControlsVisible) {
                toggleControlsVisibility();
            }
        };
    }
    
    private void resetAutoHideTimer() {
        cancelAutoHideTimer();
        autoHideHandler.postDelayed(autoHideRunnable, 5000); // Hide after 5 seconds
    }
    
    private void cancelAutoHideTimer() {
        autoHideHandler.removeCallbacks(autoHideRunnable);
    }

    private void startPulseAnimation(View view) {
        ObjectAnimator scaleDown = ObjectAnimator.ofPropertyValuesHolder(
                view,
                PropertyValuesHolder.ofFloat("scaleX", 1.1f),
                PropertyValuesHolder.ofFloat("scaleY", 1.1f));
        scaleDown.setDuration(800);
        scaleDown.setRepeatCount(ObjectAnimator.INFINITE);
        scaleDown.setRepeatMode(ObjectAnimator.REVERSE);
        scaleDown.start();
    }
    
    private void startRingingAnimation() {
        Animation anim = new AlphaAnimation(0.0f, 1.0f);
        anim.setDuration(500); 
        anim.setStartOffset(20);
        anim.setRepeatMode(Animation.REVERSE);
        anim.setRepeatCount(Animation.INFINITE);
        outgoingStatus.startAnimation(anim);
        outgoingStatus.setText("Ringing...");
    }

    private void showOutgoingUI() {
        layoutOutgoing.setVisibility(View.VISIBLE);
        layoutIncoming.setVisibility(View.GONE);
        layoutActive.setVisibility(View.GONE);
        emitStartCall();
    }

    private void createVoiceCallUI() {
        // Create a beautiful gradient overlay with user avatar for voice calls
        RelativeLayout voiceCallOverlay = new RelativeLayout(this);
        voiceCallOverlay.setId(View.generateViewId());
        voiceCallOverlay.setLayoutParams(new RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.MATCH_PARENT,
            RelativeLayout.LayoutParams.MATCH_PARENT
        ));
        voiceCallOverlay.setBackgroundResource(R.drawable.bg_neon_gradient);
        
        // Center container
        LinearLayout centerContainer = new LinearLayout(this);
        RelativeLayout.LayoutParams centerParams = new RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.WRAP_CONTENT,
            RelativeLayout.LayoutParams.WRAP_CONTENT
        );
        centerParams.addRule(RelativeLayout.CENTER_IN_PARENT);
        centerContainer.setLayoutParams(centerParams);
        centerContainer.setOrientation(LinearLayout.VERTICAL);
        centerContainer.setGravity(android.view.Gravity.CENTER);
        
        // Avatar with glow
        RelativeLayout avatarContainer = new RelativeLayout(this);
        LinearLayout.LayoutParams avatarContainerParams = new LinearLayout.LayoutParams(
            (int) (200 * getResources().getDisplayMetrics().density),
            (int) (200 * getResources().getDisplayMetrics().density)
        );
        avatarContainer.setLayoutParams(avatarContainerParams);
        
        // Glow view
        View glowView = new View(this);
        RelativeLayout.LayoutParams glowParams = new RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.MATCH_PARENT,
            RelativeLayout.LayoutParams.MATCH_PARENT
        );
        glowView.setLayoutParams(glowParams);
        glowView.setBackgroundResource(R.drawable.bg_avatar_glow);
        avatarContainer.addView(glowView);
        
        // Avatar image
        de.hdodenhof.circleimageview.CircleImageView voiceAvatar = 
            new de.hdodenhof.circleimageview.CircleImageView(this);
        RelativeLayout.LayoutParams avatarParams = new RelativeLayout.LayoutParams(
            (int) (170 * getResources().getDisplayMetrics().density),
            (int) (170 * getResources().getDisplayMetrics().density)
        );
        avatarParams.addRule(RelativeLayout.CENTER_IN_PARENT);
        voiceAvatar.setLayoutParams(avatarParams);
        
        if (targetUserAvatar != null && !targetUserAvatar.isEmpty()) {
            Glide.with(this)
                .load(targetUserAvatar)
                .placeholder(R.drawable.ic_user_placeholder)
                .error(R.drawable.ic_user_placeholder)
                .into(voiceAvatar);
        } else {
            voiceAvatar.setImageResource(R.drawable.ic_user_placeholder);
        }
        avatarContainer.addView(voiceAvatar);
        centerContainer.addView(avatarContainer);
        
        // User name
        TextView voiceName = new TextView(this);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        nameParams.topMargin = (int) (32 * getResources().getDisplayMetrics().density);
        voiceName.setLayoutParams(nameParams);
        voiceName.setText(targetUserName != null ? targetUserName : "Voice Call");
        voiceName.setTextColor(0xFFFFFFFF);
        voiceName.setTextSize(28);
        voiceName.setTypeface(null, android.graphics.Typeface.BOLD);
        voiceName.setShadowLayer(15, 0, 0, 0xFF00E5FF);
        centerContainer.addView(voiceName);
        
        // Voice call status
        TextView voiceStatus = new TextView(this);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statusParams.topMargin = (int) (12 * getResources().getDisplayMetrics().density);
        voiceStatus.setLayoutParams(statusParams);
        voiceStatus.setText("Voice Call Active");
        voiceStatus.setTextColor(0xFF00E5FF);
        voiceStatus.setTextSize(16);
        voiceStatus.setAllCaps(true);
        voiceStatus.setLetterSpacing(0.1f);
        centerContainer.addView(voiceStatus);
        
        voiceCallOverlay.addView(centerContainer);
        
        // Add to layout active (behind controls)
        layoutActive.addView(voiceCallOverlay, 0);
        
        // Start pulse animation on avatar
        startPulseAnimation(voiceAvatar);
    }
    
    private void showIncomingUI() {
        layoutOutgoing.setVisibility(View.GONE);
        layoutIncoming.setVisibility(View.VISIBLE);
        layoutActive.setVisibility(View.GONE);
        
        // Set caller name
        incomingName.setText(targetUserName != null ? targetUserName : "Unknown");
        
        // Set call type text
        String callType = isVideoCall ? "Incoming Video Call" : "Incoming Voice Call";
        incomingType.setText(callType);
        
        // Load avatar if URL provided
        if (targetUserAvatar != null && !targetUserAvatar.isEmpty()) {
            Glide.with(this)
                .load(targetUserAvatar)
                .placeholder(R.drawable.ic_user_placeholder)
                .error(R.drawable.ic_user_placeholder)
                .into(incomingAvatar);
        }
    }

    private void showActiveUI() {
        runOnUiThread(() -> {
            layoutOutgoing.setVisibility(View.GONE);
            layoutIncoming.setVisibility(View.GONE);
            layoutActive.setVisibility(View.VISIBLE);
            
            // Hide top bar (no user info/follow button during call)
            topBar.setVisibility(View.GONE);
            
            // Start with bottom controls visible
            bottomControls.setVisibility(View.VISIBLE);
            bottomControls.setAlpha(1.0f);
            areControlsVisible = true;
            
            // Start auto-hide timer
            resetAutoHideTimer();
            
            callStartTime = System.currentTimeMillis();
            timerHandler.post(timerRunnable);
            
            if (!isVideoCall) {
                // Voice call UI
                localView.setVisibility(View.GONE);
                localViewContainer.setVisibility(View.GONE);
                
                // Create voice call overlay with gradient and avatar
                createVoiceCallUI();
                
                btnToggleVideo.setImageResource(R.drawable.ic_videocam_off);
                btnToggleVideo.setEnabled(false);
                btnSwitchCamera.setEnabled(false);
            }
        });
    }
    
    private void toggleControlsVisibility() {
        areControlsVisible = !areControlsVisible;
        
        if (areControlsVisible) {
            // Only show bottom controls (top bar is always hidden)
            bottomControls.setVisibility(View.VISIBLE);
            bottomControls.animate().alpha(1.0f).translationY(0).setDuration(300).start();
            resetAutoHideTimer();
        } else {
            bottomControls.animate().alpha(0.0f).translationY(bottomControls.getHeight()).setDuration(300)
                    .withEndAction(() -> bottomControls.setVisibility(View.GONE)).start();
            cancelAutoHideTimer();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupDraggableLocalView() {
        localViewContainer.setOnTouchListener(new View.OnTouchListener() {
            private float dX, dY;
            private int lastAction;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dX = view.getX() - event.getRawX();
                        dY = view.getY() - event.getRawY();
                        lastAction = MotionEvent.ACTION_DOWN;
                        view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(100).start();
                        break;

                    case MotionEvent.ACTION_MOVE:
                        view.setY(event.getRawY() + dY);
                        view.setX(event.getRawX() + dX);
                        lastAction = MotionEvent.ACTION_MOVE;
                        break;

                    case MotionEvent.ACTION_UP:
                        view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
                        break;

                    default:
                        return false;
                }
                return true;
            }
        });
    }

    private void checkPermissionsAndStart() {
        String[] perms = {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO};
        if (ContextCompat.checkSelfPermission(this, perms[0]) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, perms[1]) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, perms, PERMISSION_REQ);
        } else {
            initWebRTC();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQ && grantResults.length > 0) {
            if (grantResults[0] == PackageManager.PERMISSION_GRANTED && grantResults[1] == PackageManager.PERMISSION_GRANTED) {
                initWebRTC();
            } else {
                Toast.makeText(this, "Permissions required for call", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    // --- WebRTC Logic ---

    private void initWebRTC() {
        eglBase = EglBase.create();
        
        localView.init(eglBase.getEglBaseContext(), null);
        remoteView.init(eglBase.getEglBaseContext(), null);
        localView.setZOrderMediaOverlay(true);
        localView.setMirror(true);
        
        PeerConnectionFactory.InitializationOptions initializationOptions =
                PeerConnectionFactory.InitializationOptions.builder(this).createInitializationOptions();
        PeerConnectionFactory.initialize(initializationOptions);

        PeerConnectionFactory.Options options = new PeerConnectionFactory.Options();
        DefaultVideoEncoderFactory defaultVideoEncoderFactory = new DefaultVideoEncoderFactory(
                eglBase.getEglBaseContext(), true, true);
        DefaultVideoDecoderFactory defaultVideoDecoderFactory = new DefaultVideoDecoderFactory(
                eglBase.getEglBaseContext());

        factory = PeerConnectionFactory.builder()
                .setOptions(options)
                .setVideoEncoderFactory(defaultVideoEncoderFactory)
                .setVideoDecoderFactory(defaultVideoDecoderFactory)
                .createPeerConnectionFactory();

        AudioSource audioSource = factory.createAudioSource(new MediaConstraints());
        localAudioTrack = factory.createAudioTrack("ARDAMSa0", audioSource);

        if (isVideoCall) {
            videoCapturer = createCameraCapturer(new Camera2Enumerator(this));
            if (videoCapturer != null) {
                surfaceTextureHelper = SurfaceTextureHelper.create("CaptureThread", eglBase.getEglBaseContext());
                VideoSource videoSource = factory.createVideoSource(false);
                videoCapturer.initialize(surfaceTextureHelper, getApplicationContext(), videoSource.getCapturerObserver());
                videoCapturer.startCapture(720, 1280, 30);
                localVideoTrack = factory.createVideoTrack("ARDAMSv0", videoSource);
                localVideoTrack.addSink(localView);
            }
        }

        createPeerConnection();
        
        if (!isCaller) {
            emitCallAccepted();
            showActiveUI();
        }
    }

    private VideoCapturer createCameraCapturer(Camera2Enumerator enumerator) {
        final String[] deviceNames = enumerator.getDeviceNames();
        for (String deviceName : deviceNames) {
            if (enumerator.isFrontFacing(deviceName)) {
                return enumerator.createCapturer(deviceName, null);
            }
        }
        for (String deviceName : deviceNames) {
            if (!enumerator.isFrontFacing(deviceName)) {
                return enumerator.createCapturer(deviceName, null);
            }
        }
        return null;
    }

    private void createPeerConnection() {
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();
        iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());

        PeerConnection.RTCConfiguration rtcConfig = new PeerConnection.RTCConfiguration(iceServers);
        rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;

        peerConnection = factory.createPeerConnection(rtcConfig, new PeerConnection.Observer() {
            @Override
            public void onIceCandidate(IceCandidate iceCandidate) {
                emitPrivateIceCandidate(iceCandidate);
            }

            @Override
            public void onTrack(RtpTransceiver transceiver) {
                if (transceiver.getReceiver().track() instanceof VideoTrack) {
                    VideoTrack remoteVideoTrack = (VideoTrack) transceiver.getReceiver().track();
                    runOnUiThread(() -> remoteVideoTrack.addSink(remoteView));
                }
            }

            @Override public void onSignalingChange(PeerConnection.SignalingState ss) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState ics) {}
            @Override public void onIceConnectionReceivingChange(boolean b) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState igs) {}
            @Override public void onIceCandidatesRemoved(IceCandidate[] ics) {}
            @Override public void onAddStream(MediaStream ms) {}
            @Override public void onRemoveStream(MediaStream ms) {}
            @Override public void onDataChannel(DataChannel dc) {}
            @Override public void onRenegotiationNeeded() {}
            @Override public void onAddTrack(RtpReceiver rr, MediaStream[] mss) {}
        });

        if (localAudioTrack != null && peerConnection != null) {
            peerConnection.addTrack(localAudioTrack);
        }
        if (localVideoTrack != null && peerConnection != null) {
            peerConnection.addTrack(localVideoTrack);
        }
    }
    
    // --- Socket & Signaling ---

    private void setupSocketListeners() {
        socket.off("private-call-accepted");
        socket.off("private-call-rejected");
        socket.off("receive-private-offer");
        socket.off("receive-private-answer");
        socket.off("receive-private-ice");
        socket.off("private-call-ended");
        socket.off("target-unavailable");

        socket.on("private-call-accepted", args -> runOnUiThread(() -> {
            showActiveUI();
            createOffer(); 
        }));
        
        socket.on("private-call-rejected", args -> runOnUiThread(() -> {
            Toast.makeText(this, "Call Rejected", Toast.LENGTH_SHORT).show();
            finish();
        }));

        socket.on("target-unavailable", args -> runOnUiThread(() -> {
            Toast.makeText(this, "User is not online.", Toast.LENGTH_SHORT).show();
            finish();
        }));

        socket.on("receive-private-offer", args -> {
            try {
                SessionDescription sdp = new SessionDescription(SessionDescription.Type.OFFER, ((JSONObject) args[0]).getString("offer"));
                peerConnection.setRemoteDescription(new SimpleSdpObserver(), sdp);
                createAnswer();
            } catch (Exception e) { e.printStackTrace(); }
        });

        socket.on("receive-private-answer", args -> {
            try {
                SessionDescription sdp = new SessionDescription(SessionDescription.Type.ANSWER, ((JSONObject) args[0]).getString("answer"));
                peerConnection.setRemoteDescription(new SimpleSdpObserver(), sdp);
            } catch (Exception e) { e.printStackTrace(); }
        });

        socket.on("receive-private-ice", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                peerConnection.addIceCandidate(new IceCandidate(data.getString("sdpMid"), data.getInt("sdpMLineIndex"), data.getString("candidate")));
            } catch (Exception e) { e.printStackTrace(); }
        });
        
        socket.on("private-call-ended", args -> runOnUiThread(() -> {
            Toast.makeText(this, "Call Ended", Toast.LENGTH_SHORT).show();
            finish();
        }));
    }

    private void emitStartCall() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("callerId", currentUserId);
            obj.put("targetId", targetUserId);
            obj.put("isVideo", isVideoCall);
            obj.put("room", roomName);
            obj.put("callerName", "User");
            socket.emit("start-private-call", obj);
        } catch (JSONException e) { e.printStackTrace(); }
    }
    
    private void emitCallAccepted() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("callerId", targetUserId);
            obj.put("room", roomName);
            socket.emit("accept-private-call", obj);
        } catch (JSONException e) { e.printStackTrace(); }
    }
    
    private void emitCallRejected() {
         try {
            JSONObject obj = new JSONObject();
            obj.put("callerId", targetUserId);
            socket.emit("reject-private-call", obj);
        } catch (JSONException e) { e.printStackTrace(); }
    }
    
    private void emitEndCall() {
         try {
            JSONObject obj = new JSONObject();
            obj.put("targetId", targetUserId);
            socket.emit("end-private-call", obj);
        } catch (JSONException e) { e.printStackTrace(); }
    }

    private void createOffer() {
        peerConnection.createOffer(new SimpleSdpObserver() {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                peerConnection.setLocalDescription(new SimpleSdpObserver(), sdp);
                try {
                    JSONObject obj = new JSONObject();
                    obj.put("offer", sdp.description);
                    obj.put("targetId", targetUserId);
                    obj.put("room", roomName);
                    socket.emit("send-private-offer", obj);
                } catch (JSONException e) { e.printStackTrace(); }
            }
        }, new MediaConstraints());
    }

    private void createAnswer() {
        peerConnection.createAnswer(new SimpleSdpObserver() {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                peerConnection.setLocalDescription(new SimpleSdpObserver(), sdp);
                 try {
                    JSONObject obj = new JSONObject();
                    obj.put("answer", sdp.description);
                    obj.put("targetId", targetUserId);
                    obj.put("room", roomName);
                    socket.emit("send-private-answer", obj);
                } catch (JSONException e) { e.printStackTrace(); }
            }
        }, new MediaConstraints());
    }

    private void emitPrivateIceCandidate(IceCandidate iceCandidate) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("candidate", iceCandidate.sdp);
            obj.put("sdpMid", iceCandidate.sdpMid);
            obj.put("sdpMLineIndex", iceCandidate.sdpMLineIndex);
            obj.put("targetId", targetUserId);
            obj.put("room", roomName);
            socket.emit("send-private-ice", obj);
        } catch (JSONException e) { e.printStackTrace(); }
    }
    
    // --- Local Controls ---

    private void toggleMute() {
        isMuted = !isMuted;
        if (localAudioTrack != null) localAudioTrack.setEnabled(!isMuted);
        
        // Animate icon change
        btnMute.animate().scaleX(0.8f).scaleY(0.8f).setDuration(100).withEndAction(() -> {
            btnMute.setImageResource(isMuted ? R.drawable.ic_mic_off : R.drawable.ic_mic_on);
            btnMute.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
        }).start();
        
        resetAutoHideTimer();
    }
    
    private void toggleVideo() {
        isVideoOff = !isVideoOff;
        if (localVideoTrack != null) localVideoTrack.setEnabled(!isVideoOff);
        
        // Animate icon change
        btnToggleVideo.animate().scaleX(0.8f).scaleY(0.8f).setDuration(100).withEndAction(() -> {
            btnToggleVideo.setImageResource(isVideoOff ? R.drawable.ic_videocam_off : R.drawable.ic_videocam_on);
            btnToggleVideo.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
        }).start();
        
        resetAutoHideTimer();
    }
    
    private void switchCamera() {
        if (videoCapturer instanceof CameraVideoCapturer && !isCameraSwitching) {
            isCameraSwitching = true;
            ((CameraVideoCapturer) videoCapturer).switchCamera(new CameraVideoCapturer.CameraSwitchHandler() {
                @Override public void onCameraSwitchDone(boolean b) { isCameraSwitching = false; }
                @Override public void onCameraSwitchError(String s) { isCameraSwitching = false; }
            });
        }
    }

    private void endCall() {
        emitEndCall();
        cleanup();
        finish();
    }
    
    private void cleanup() {
        timerHandler.removeCallbacks(timerRunnable);
        autoHideHandler.removeCallbacks(autoHideRunnable);
        if (peerConnection != null) peerConnection.close();
        if (videoCapturer != null) {
            try { videoCapturer.stopCapture(); } catch (InterruptedException e) { e.printStackTrace(); }
            videoCapturer.dispose();
        }
        if (localView != null) localView.release();
        if (remoteView != null) remoteView.release();
        if (eglBase != null) eglBase.release();
        
        socket.off("private-call-accepted");
        socket.off("private-call-rejected");
        socket.off("receive-private-offer");
        socket.off("receive-private-answer");
        socket.off("receive-private-ice");
        socket.off("private-call-ended");
    }

    @Override
    protected void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    private static class SimpleSdpObserver implements SdpObserver {
        @Override public void onCreateSuccess(SessionDescription s) {}
        @Override public void onSetSuccess() {}
        @Override public void onCreateFailure(String s) {}
        @Override public void onSetFailure(String s) {}
    }
}
