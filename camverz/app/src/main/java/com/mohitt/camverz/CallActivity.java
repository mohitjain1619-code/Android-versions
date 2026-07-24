package com.mohitt.camverz;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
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
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import de.hdodenhof.circleimageview.CircleImageView;

import java.util.Date;
import java.util.Map;

import org.json.JSONException;
import org.json.JSONObject;
import org.webrtc.AudioSource;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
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
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RendererCommon;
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

import io.socket.client.Socket;

public class CallActivity extends AppCompatActivity {

    private static final String TAG = "CALL_ACTIVITY";
    private static final int PERMISSION_REQ = 101;

    private SurfaceViewRenderer localView, remoteView;
    private ImageButton btnMute, btnSwitchCamera, btnEnd, btnToggleVideo;
    private RelativeLayout controlsContainer, callContainer;
    private FrameLayout localViewContainer;
    private LinearLayout bottomControls, topUserInfoBar;
    private CircleImageView peerAvatar;
    private TextView connectionStatus, peerName, followButton;
    private View connectionDot;
    private androidx.cardview.widget.CardView followButtonCard;

    private boolean isMuted = false, isVideoOff = false;
    private boolean isCameraSwitching = false;
    private boolean areControlsVisible = true;

    private EglBase eglBase;
    private VideoCapturer videoCapturer;
    private PeerConnectionFactory factory;
    private PeerConnection peerConnection;
    private SurfaceTextureHelper surfaceTextureHelper;

    private VideoTrack localVideoTrack;
    private AudioTrack localAudioTrack;

    private String peerId, myUid, roomName;
    private String peerNameValue, peerAvatarUrl;
    private Socket socket;
    private boolean isInitiator = false;
    private boolean callEnded = false;
    private boolean isFollowing = false;
    private boolean isUpdatingFollow = false;

    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private final Handler autoHideHandler = new Handler(Looper.getMainLooper());
    private Runnable autoHideRunnable;
    private final Runnable timeoutRunnable = () -> {
        if (!callEnded) {
            Toast.makeText(CallActivity.this, "Call Timed Out!", Toast.LENGTH_SHORT).show();
            disconnect();
        }
    };

    private static class SimpleSdp implements SdpObserver {
        private final String eventName;
        public SimpleSdp(String eventName) { this.eventName = eventName; }
        @Override public void onCreateSuccess(SessionDescription s) { Log.d(TAG, eventName + " - onCreateSuccess"); }
        @Override public void onSetSuccess() { Log.d(TAG, eventName + " - onSetSuccess"); }
        @Override public void onCreateFailure(String s) { Log.e(TAG, eventName + " - onCreateFailure: " + s); }
        @Override public void onSetFailure(String s) { Log.e(TAG, eventName + " - onSetFailure: " + s); }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_call);

        // Extra protection for video call
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        peerId = getIntent().getStringExtra("peer");
        myUid = FirebaseAuth.getInstance().getUid();
        socket = SocketManager.getInstance();

        roomName = myUid.compareTo(peerId) < 0 ? myUid + "_" + peerId : peerId + "_" + myUid;
        isInitiator = myUid.compareTo(peerId) < 0;

        initUI();
        checkPermissions();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (videoCapturer != null) {
            try {
                videoCapturer.stopCapture();
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (videoCapturer != null) {
            try {
                videoCapturer.startCapture(720, 1280, 30);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
    
    private void initUI() {
        localView = findViewById(R.id.localView);
        remoteView = findViewById(R.id.remoteView);
        btnMute = findViewById(R.id.btnMute);
        btnSwitchCamera = findViewById(R.id.btnSwitchCamera);
        btnEnd = findViewById(R.id.btnEnd);
        btnToggleVideo = findViewById(R.id.btnToggleVideo);
        controlsContainer = findViewById(R.id.controls_container);
        callContainer = findViewById(R.id.call_container);
        localViewContainer = findViewById(R.id.local_view_container);
        bottomControls = findViewById(R.id.bottom_controls);
        topUserInfoBar = findViewById(R.id.top_user_info_bar);
        connectionStatus = findViewById(R.id.connection_status);
        connectionDot = findViewById(R.id.connection_dot);
        peerAvatar = findViewById(R.id.peer_avatar);
        peerName = findViewById(R.id.peer_name);
        followButton = findViewById(R.id.follow_button);
        followButtonCard = findViewById(R.id.follow_button_card);

        btnMute.setOnClickListener(v -> toggleMute());
        btnSwitchCamera.setOnClickListener(v -> switchCamera());
        btnEnd.setOnClickListener(v -> disconnect());
        btnToggleVideo.setOnClickListener(v -> toggleVideo());
        followButton.setOnClickListener(v -> handleFollowClick());
        
        remoteView.setOnClickListener(v -> toggleControlsVisibility());
        setupDraggableLocalView();
        setupButtonAnimations();
        setupAutoHideControls();
        startConnectionAnimation();
        loadPeerUserInfo();
    }

    private void checkPermissions() {
        String[] perm = {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO};
        if (ContextCompat.checkSelfPermission(this, perm[0]) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, perm[1]) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, perm, PERMISSION_REQ);
        } else {
            startCall();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQ && grantResults.length > 0) {
            if (grantResults[0] == PackageManager.PERMISSION_GRANTED && grantResults[1] == PackageManager.PERMISSION_GRANTED) {
                startCall();
            } else {
                Toast.makeText(this, "Camera & Audio permissions are required.", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    private void startCall() {
        CallManager.setCallActive(true);
        setupViews();
        initWebRTC();
        setupSocket();
        initPeerConnection();

        try {
            Log.d(TAG, "Emitting join-call-room for room: " + roomName);
            JSONObject roomInfo = new JSONObject();
            roomInfo.put("room", roomName);
            roomInfo.put("uid", myUid);
            socket.emit("join-call-room", roomInfo);
        } catch (JSONException e) {
            e.printStackTrace();
        }
        timeoutHandler.postDelayed(timeoutRunnable, 15000);
    }

    private void setupViews() {
        eglBase = EglBase.create();
        localView.init(eglBase.getEglBaseContext(), null);
        remoteView.init(eglBase.getEglBaseContext(), null);
        localView.setZOrderMediaOverlay(true);
        localView.setMirror(true);
        remoteView.setMirror(false);
    }

    private void initWebRTC() {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(this).createInitializationOptions());
        factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(eglBase.getEglBaseContext(), true, true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(eglBase.getEglBaseContext()))
                .createPeerConnectionFactory();

        AudioSource audioSource = factory.createAudioSource(new MediaConstraints());
        localAudioTrack = factory.createAudioTrack("AUDIO", audioSource);

        videoCapturer = createCapturer();
        surfaceTextureHelper = SurfaceTextureHelper.create("capture", eglBase.getEglBaseContext());
        VideoSource videoSource = factory.createVideoSource(videoCapturer.isScreencast());

        videoCapturer.initialize(surfaceTextureHelper, getApplicationContext(), videoSource.getCapturerObserver());
        videoCapturer.startCapture(720, 1280, 30);

        localVideoTrack = factory.createVideoTrack("VIDEO", videoSource);
        localVideoTrack.addSink(localView);
    }

    private VideoCapturer createCapturer() {
        Camera2Enumerator enumerator = new Camera2Enumerator(this);
        for (String deviceName : enumerator.getDeviceNames()) {
            if (enumerator.isFrontFacing(deviceName)) {
                return enumerator.createCapturer(deviceName, null);
            }
        }
        return enumerator.createCapturer(enumerator.getDeviceNames()[0], null); // Fallback
    }

    private void initPeerConnection() {
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();
        iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());

        PeerConnection.RTCConfiguration rtcConfig = new PeerConnection.RTCConfiguration(iceServers);
        rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        
        peerConnection = factory.createPeerConnection(rtcConfig, new PeerConnection.Observer() {
            @Override
            public void onIceCandidate(IceCandidate iceCandidate) {
                Log.d(TAG, "onIceCandidate: Sending ICE candidate");
                sendIce(iceCandidate);
            }

            @Override
            public void onTrack(RtpTransceiver transceiver) {
                Log.d(TAG, "onTrack: Remote track received");
                if (transceiver.getReceiver().track() instanceof VideoTrack) {
                    VideoTrack remoteVideoTrack = (VideoTrack) transceiver.getReceiver().track();
                    runOnUiThread(() -> remoteVideoTrack.addSink(remoteView));
                }
            }
            
            @Override public void onConnectionChange(PeerConnection.PeerConnectionState s) {
                Log.d(TAG, "onConnectionChange: " + s);
                if (s == PeerConnection.PeerConnectionState.DISCONNECTED || s == PeerConnection.PeerConnectionState.CLOSED || s == PeerConnection.PeerConnectionState.FAILED) {
                    disconnect();
                }
            }

            // Unused mandatory overrides
            @Override public void onSignalingChange(PeerConnection.SignalingState s) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState s) {}
            @Override public void onIceConnectionReceivingChange(boolean b) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState s) {}
            @Override public void onIceCandidatesRemoved(IceCandidate[] i) {}
            @Override public void onAddStream(MediaStream s) {}
            @Override public void onRemoveStream(MediaStream s) {}
            @Override public void onDataChannel(DataChannel d) {}
            @Override public void onRenegotiationNeeded() {}
            @Override public void onAddTrack(RtpReceiver r, MediaStream[] s) {}
        });

        if (localVideoTrack != null && peerConnection != null) {
            peerConnection.addTrack(localVideoTrack);
        }
        if (localAudioTrack != null && peerConnection != null) {
            peerConnection.addTrack(localAudioTrack);
        }
    }

    private void fetchIceServersAndStartCall() {
        String iceUrl = "https://ultra-backend-production.up.railway.app/webrtc/ice";
        OkHttpClient client = new OkHttpClient();
        Request request = new Request.Builder()
                .url(iceUrl)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, java.io.IOException e) {
                Log.e(TAG, "Failed to fetch ICE servers: " + e.getMessage());
                runOnUiThread(() -> {
                    Toast.makeText(CallActivity.this, "Failed to fetch ICE servers", Toast.LENGTH_LONG).show();
                    finish();
                });
            }

            @Override
            public void onResponse(Call call, Response response) throws java.io.IOException {
                if (!response.isSuccessful()) {
                    runOnUiThread(() -> {
                        Toast.makeText(CallActivity.this, "Failed to fetch ICE servers", Toast.LENGTH_LONG).show();
                        finish();
                    });
                    return;
                }

                String body = response.body().string();

                // 🔴 YE LINE ADD KARO
                Log.d("ICE", "ICE RESPONSE = " + body);

                List<PeerConnection.IceServer> iceServers = parseIceServers(body);

                // 🔴 YE LINE ADD KARO
                Log.d("ICE", "PARSED ICE = " + iceServers.toString());

                runOnUiThread(() -> startCallWithIceServers(iceServers));
            }
        });
    }

    private List<PeerConnection.IceServer> parseIceServers(String json) {
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();
        try {
            JSONObject jsonObj = new JSONObject(json);
            if (jsonObj.has("iceServers")) {
                // Parse the iceServers array from backend response
                org.json.JSONArray array = jsonObj.getJSONArray("iceServers");
                for (int i = 0; i < array.length(); i++) {
                    JSONObject serverObj = array.getJSONObject(i);
                    if (serverObj.has("urls")) {
                        Object urlsObj = serverObj.get("urls");
                        
                        if (urlsObj instanceof String) {
                            // Single URL string
                            iceServers.add(PeerConnection.IceServer.builder((String) urlsObj).createIceServer());
                        } else if (urlsObj instanceof org.json.JSONArray) {
                            // Array of URLs
                            org.json.JSONArray urlArray = (org.json.JSONArray) urlsObj;
                            List<String> urls = new ArrayList<>();
                            for (int j = 0; j < urlArray.length(); j++) {
                                urls.add(urlArray.getString(j));
                            }
                            PeerConnection.IceServer.Builder builder = PeerConnection.IceServer.builder(urls);
                            
                            // Handle TURN credentials if present
                            if (serverObj.has("username") && serverObj.has("credential")) {
                                builder.setUsername(serverObj.getString("username"));
                                builder.setPassword(serverObj.getString("credential"));
                            }
                            iceServers.add(builder.createIceServer());
                        }
                    }
                }
            }
        } catch (JSONException e) {
            Log.e(TAG, "Error parsing ICE servers: " + e.getMessage());
        }
        
        // Fallback to default STUN servers if parsing fails
        if (iceServers.isEmpty()) {
            iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
            iceServers.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
        }
        
        return iceServers;
    }

    private void startCallWithIceServers(List<PeerConnection.IceServer> iceServers) {
        if (peerConnection != null) {
            // Recreate PeerConnection with the fetched ICE servers
            peerConnection.close();
            peerConnection.dispose();
        }

        PeerConnection.RTCConfiguration rtcConfig = new PeerConnection.RTCConfiguration(iceServers);
        rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        
        peerConnection = factory.createPeerConnection(rtcConfig, new PeerConnection.Observer() {
            @Override
            public void onIceCandidate(IceCandidate iceCandidate) {
                Log.d(TAG, "onIceCandidate: Sending ICE candidate");
                sendIce(iceCandidate);
            }

            @Override
            public void onTrack(RtpTransceiver transceiver) {
                Log.d(TAG, "onTrack: Remote track received");
                if (transceiver.getReceiver().track() instanceof VideoTrack) {
                    VideoTrack remoteVideoTrack = (VideoTrack) transceiver.getReceiver().track();
                    runOnUiThread(() -> remoteVideoTrack.addSink(remoteView));
                }
            }
            
            @Override public void onConnectionChange(PeerConnection.PeerConnectionState s) {
                Log.d(TAG, "onConnectionChange: " + s);
                if (s == PeerConnection.PeerConnectionState.DISCONNECTED || s == PeerConnection.PeerConnectionState.CLOSED || s == PeerConnection.PeerConnectionState.FAILED) {
                    disconnect();
                }
            }

            // Unused mandatory overrides
            @Override public void onSignalingChange(PeerConnection.SignalingState s) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState s) {}
            @Override public void onIceConnectionReceivingChange(boolean b) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState s) {}
            @Override public void onIceCandidatesRemoved(IceCandidate[] i) {}
            @Override public void onAddStream(MediaStream s) {}
            @Override public void onRemoveStream(MediaStream s) {}
            @Override public void onDataChannel(DataChannel d) {}
            @Override public void onRenegotiationNeeded() {}
            @Override public void onAddTrack(RtpReceiver r, MediaStream[] s) {}
        });

        if (localVideoTrack != null && peerConnection != null) {
            peerConnection.addTrack(localVideoTrack);
        }
        if (localAudioTrack != null && peerConnection != null) {
            peerConnection.addTrack(localAudioTrack);
        }

        // Continue with socket emit
        try {
            Log.d(TAG, "Emitting join-call-room for room: " + roomName);
            JSONObject roomInfo = new JSONObject();
            roomInfo.put("room", roomName);
            roomInfo.put("uid", myUid);
            socket.emit("join-call-room", roomInfo);
        } catch (JSONException e) {
            e.printStackTrace();
        }
        timeoutHandler.postDelayed(timeoutRunnable, 15000);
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
        btnEnd.setOnTouchListener(buttonAnimator);
        btnToggleVideo.setOnTouchListener(buttonAnimator);
        
        // Add follow button animation
        followButton.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    followButtonCard.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    followButtonCard.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    v.performClick();
                    break;
            }
            return true;
        });
    }
    
    private void setupAutoHideControls() {
        autoHideRunnable = () -> {
            if (areControlsVisible) {
                toggleControlsVisibility();
            }
        };
        // Start with controls visible, auto-hide after 5 seconds
        areControlsVisible = true;
        resetAutoHideTimer();
    }
    
    private void resetAutoHideTimer() {
        cancelAutoHideTimer();
        autoHideHandler.postDelayed(autoHideRunnable, 5000);
    }
    
    private void cancelAutoHideTimer() {
        autoHideHandler.removeCallbacks(autoHideRunnable);
    }
    
    private void startConnectionAnimation() {
        // Pulse animation for connection dot
        connectionDot.animate()
                .scaleX(1.3f)
                .scaleY(1.3f)
                .alpha(0.7f)
                .setDuration(800)
                .withEndAction(() -> {
                    connectionDot.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .alpha(1.0f)
                            .setDuration(800)
                            .withEndAction(this::startConnectionAnimation)
                            .start();
                })
                .start();
    }

    private void toggleControlsVisibility() {
        areControlsVisible = !areControlsVisible;
        
        if (areControlsVisible) {
            topUserInfoBar.setVisibility(View.VISIBLE);
            bottomControls.setVisibility(View.VISIBLE);
            topUserInfoBar.animate().alpha(1.0f).translationY(0).setDuration(300).start();
            bottomControls.animate().alpha(1.0f).translationY(0).setDuration(300).start();
            resetAutoHideTimer();
        } else {
            topUserInfoBar.animate().alpha(0.0f).translationY(-topUserInfoBar.getHeight()).setDuration(300)
                    .withEndAction(() -> topUserInfoBar.setVisibility(View.GONE)).start();
            bottomControls.animate().alpha(0.0f).translationY(bottomControls.getHeight()).setDuration(300)
                    .withEndAction(() -> bottomControls.setVisibility(View.GONE)).start();
            cancelAutoHideTimer();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupDraggableLocalView() {
        localViewContainer.setOnTouchListener(new View.OnTouchListener() {
            private float dX, dY;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dX = view.getX() - event.getRawX();
                        dY = view.getY() - event.getRawY();
                        view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(100).start();
                        break;

                    case MotionEvent.ACTION_MOVE:
                        view.setY(event.getRawY() + dY);
                        view.setX(event.getRawX() + dX);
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

    private void setupSocket() {
        socket.off(); // Clean slate

        socket.on("peer-ready", args -> {
            Log.d(TAG, "Socket: peer-ready received");
            timeoutHandler.removeCallbacks(timeoutRunnable);
            if (isInitiator) createOffer();
        });

        socket.on("receive-offer", args -> {
            Log.d(TAG, "Socket: receive-offer received");
            try {
                JSONObject data = (JSONObject) args[0];
                String offerSdp = data.getString("offer");
                SessionDescription sdp = new SessionDescription(SessionDescription.Type.OFFER, offerSdp);
                if (peerConnection != null) {
                    peerConnection.setRemoteDescription(new SimpleSdp("RemoteOffer"), sdp);
                    createAnswer();
                }
            } catch (JSONException e) {
                Log.e(TAG, "Error processing receive-offer", e);
            }
        });

        socket.on("receive-answer", args -> {
            Log.d(TAG, "Socket: receive-answer received");
            try {
                JSONObject data = (JSONObject) args[0];
                String answerSdp = data.getString("answer");
                SessionDescription sdp = new SessionDescription(SessionDescription.Type.ANSWER, answerSdp);
                if (peerConnection != null) {
                    peerConnection.setRemoteDescription(new SimpleSdp("RemoteAnswer"), sdp);
                }
            } catch (JSONException e) {
                Log.e(TAG, "Error processing receive-answer", e);
            }
        });

        socket.on("receive-ice", args -> {
            Log.d(TAG, "Socket: receive-ice received");
            try {
                JSONObject data = (JSONObject) args[0];
                IceCandidate candidate = new IceCandidate(
                        data.getString("sdpMid"),
                        data.getInt("sdpMLineIndex"),
                        data.getString("candidate")
                );
                if (peerConnection != null) {
                    peerConnection.addIceCandidate(candidate);
                }
            } catch (JSONException e) {
                Log.e(TAG, "Error processing receive-ice", e);
            }
        });
    }

    private void createOffer() {
        if (peerConnection == null) return;
        Log.d(TAG, "Creating WebRTC Offer");
        peerConnection.createOffer(new SimpleSdp("CreateOffer") {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                super.onCreateSuccess(sdp);
                if (peerConnection != null) {
                    peerConnection.setLocalDescription(new SimpleSdp("LocalOffer"), sdp);
                    sendOffer(sdp);
                }
            }
        }, new MediaConstraints());
    }

    private void createAnswer() {
        if (peerConnection == null) return;
        Log.d(TAG, "Creating WebRTC Answer");
        peerConnection.createAnswer(new SimpleSdp("CreateAnswer") {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                super.onCreateSuccess(sdp);
                if (peerConnection != null) {
                    peerConnection.setLocalDescription(new SimpleSdp("LocalAnswer"), sdp);
                    sendAnswer(sdp);
                }
            }
        }, new MediaConstraints());
    }

    private void sendOffer(SessionDescription sdp) {
        try {
            Log.d(TAG, "Sending offer to peer");
            JSONObject offer = new JSONObject();
            offer.put("to", peerId);
            offer.put("offer", sdp.description);
            offer.put("room", roomName);
            socket.emit("send-offer", offer);
        } catch (JSONException e) {
            Log.e(TAG, "Error sending offer", e);
        }
    }

    private void sendAnswer(SessionDescription sdp) {
        try {
            Log.d(TAG, "Sending answer to peer");
            JSONObject answer = new JSONObject();
            answer.put("to", peerId);
            answer.put("answer", sdp.description);
            answer.put("room", roomName);
            socket.emit("send-answer", answer);
        } catch (JSONException e) {
            Log.e(TAG, "Error sending answer", e);
        }
    }

    private void sendIce(IceCandidate candidate) {
        try {
            JSONObject ice = new JSONObject();
            ice.put("to", peerId);
            ice.put("candidate", candidate.sdp);
            ice.put("sdpMid", candidate.sdpMid);
            ice.put("sdpMLineIndex", candidate.sdpMLineIndex);
            ice.put("room", roomName);
            socket.emit("send-ice", ice);
        } catch (JSONException e) {
            Log.e(TAG, "Error sending ICE candidate", e);
        }
    }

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
            Log.d(TAG, "Switching camera");
            ((CameraVideoCapturer) videoCapturer).switchCamera(new CameraVideoCapturer.CameraSwitchHandler() {
                @Override
                public void onCameraSwitchDone(boolean isFront) {
                    isCameraSwitching = false;
                }
                @Override
                public void onCameraSwitchError(String s) {
                    isCameraSwitching = false;
                    Log.e(TAG, "Camera switch error: " + s);
                }
            });
        }
    }

    private void disconnect() {
        if (callEnded) {
            return;
        }
        callEnded = true;
        Log.d(TAG, "Disconnecting call and releasing ALL resources.");

        CallManager.setCallActive(false);
        timeoutHandler.removeCallbacks(timeoutRunnable);
        autoHideHandler.removeCallbacks(autoHideRunnable);
        
        try {
            JSONObject leaveData = new JSONObject();
            leaveData.put("room", roomName);
            leaveData.put("uid", myUid);
            socket.emit("leave-call-room", leaveData);
            Log.d(TAG, "✅ Emitted leave-call-room");
        } catch (JSONException e) {
            Log.e(TAG, "Error leaving room", e);
        }

        socket.off(); // Remove all listeners

        if (localVideoTrack != null) {
            localVideoTrack.removeSink(localView);
        }

        if (videoCapturer != null) {
            try { 
                videoCapturer.stopCapture(); 
            } catch (InterruptedException e) { 
                e.printStackTrace(); 
            }
            videoCapturer.dispose();
            videoCapturer = null;
        }
        
        if (localVideoTrack != null) {
            localVideoTrack.dispose();
        }
        if (localAudioTrack != null) {
            localAudioTrack.dispose();
        }
        
        if (surfaceTextureHelper != null) {
            surfaceTextureHelper.dispose();
            surfaceTextureHelper = null;
        }

        if (peerConnection != null) {
            peerConnection.close();
            peerConnection.dispose();
            peerConnection = null;
        }
        
        runOnUiThread(() -> {
            if (localView != null) {
                localView.release();
            }
            if (remoteView != null) {
                remoteView.release();
            }
        });

        if (factory != null) {
            factory.dispose();
            factory = null;
        }

        if (eglBase != null) {
            eglBase.release();
            eglBase = null;
        }

        finish();
    }

    private void loadPeerUserInfo() {
        if (peerId == null || peerId.isEmpty()) {
            Log.e(TAG, "loadPeerUserInfo: peerId is null or empty");
            peerName.setText("Unknown User");
            return;
        }

        Log.d(TAG, "loadPeerUserInfo: Loading info for peerId: " + peerId);
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        db.collection("users").document(peerId).get()
            .addOnSuccessListener(documentSnapshot -> {
                if (documentSnapshot.exists()) {
                    User peerUser = documentSnapshot.toObject(User.class);
                    if (peerUser != null) {
                        peerNameValue = peerUser.getName();
                        peerAvatarUrl = peerUser.getAvatar();
                        
                        // Fallback to photoUrl if avatar is invalid
                        if (peerAvatarUrl == null || peerAvatarUrl.isEmpty() || !peerAvatarUrl.startsWith("http")) {
                            peerAvatarUrl = peerUser.getPhotoUrl();
                        }
                        
                        Log.d(TAG, "loadPeerUserInfo: Found user - Name: " + peerNameValue + ", Avatar URL: " + peerAvatarUrl);
                        
                        // Update UI
                        peerName.setText(peerNameValue != null ? peerNameValue : "Unknown");
                        
                        // Load avatar - always use Glide for proper image handling
                        Glide.with(CallActivity.this)
                            .load(peerAvatarUrl)
                            .placeholder(R.drawable.ic_user_placeholder)
                            .error(R.drawable.ic_user_placeholder)
                            .circleCrop()
                            .into(peerAvatar);
                        
                        // Check follow status
                        checkFollowStatus();
                    } else {
                        Log.e(TAG, "loadPeerUserInfo: User object is null");
                    }
                } else {
                    Log.e(TAG, "loadPeerUserInfo: Document does not exist for peerId: " + peerId);
                }
            })
            .addOnFailureListener(e -> {
                Log.e(TAG, "Error loading peer user info: " + e.getMessage());
                peerName.setText("Unknown User");
            });
    }

    private void checkFollowStatus() {
        if (myUid == null || peerId == null) return;

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        db.collection("users").document(myUid)
            .collection("following").document(peerId)
            .get()
            .addOnSuccessListener(documentSnapshot -> {
                isFollowing = documentSnapshot.exists();
                updateFollowButtonUI();
            })
            .addOnFailureListener(e -> {
                Log.e(TAG, "Error checking follow status: " + e.getMessage());
            });
    }

    private void updateFollowButtonUI() {
        if (isFollowing) {
            followButton.setText("Following");
            followButton.setBackgroundResource(R.drawable.bg_following_button);
        } else {
            followButton.setText("Follow");
            followButton.setBackgroundResource(R.drawable.bg_follow_button);
        }
    }

    private void handleFollowClick() {
        if (isUpdatingFollow || myUid == null || peerId == null) return;
        
        isUpdatingFollow = true;
        followButton.setEnabled(false);

        if (isFollowing) {
            unfollowUser();
        } else {
            followUser();
        }
    }

    private void followUser() {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        
        // Get current user data for notification
        db.collection("users").document(myUid).get()
            .addOnSuccessListener(userDocument -> {
                if (userDocument.exists()) {
                    User currentUser = userDocument.toObject(User.class);
                    if (currentUser == null) {
                        isUpdatingFollow = false;
                        followButton.setEnabled(true);
                        return;
                    }

                    WriteBatch batch = db.batch();

                    // Add to my following
                    batch.set(
                        db.collection("users").document(myUid)
                            .collection("following").document(peerId),
                        Map.of("ts", FieldValue.serverTimestamp())
                    );

                    // Add to their followers
                    batch.set(
                        db.collection("users").document(peerId)
                            .collection("followers").document(myUid),
                        Map.of("ts", FieldValue.serverTimestamp())
                    );

                    batch.commit().addOnSuccessListener(v -> {
                        isFollowing = true;
                        isUpdatingFollow = false;
                        followButton.setEnabled(true);
                        updateFollowButtonUI();
                        
                        // Create notification
                        createFollowNotification(currentUser);
                        
                        Toast.makeText(this, "Following " + peerNameValue, Toast.LENGTH_SHORT).show();
                    }).addOnFailureListener(e -> {
                        isUpdatingFollow = false;
                        followButton.setEnabled(true);
                        Toast.makeText(this, "Failed to follow user", Toast.LENGTH_SHORT).show();
                    });
                } else {
                    isUpdatingFollow = false;
                    followButton.setEnabled(true);
                }
            })
            .addOnFailureListener(e -> {
                isUpdatingFollow = false;
                followButton.setEnabled(true);
                Toast.makeText(this, "Failed to follow user: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            });
    }

    private void unfollowUser() {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        WriteBatch batch = db.batch();

        batch.delete(
            db.collection("users").document(myUid)
                .collection("following").document(peerId)
        );
        
        batch.delete(
            db.collection("users").document(peerId)
                .collection("followers").document(myUid)
        );

        batch.commit().addOnSuccessListener(v -> {
            isFollowing = false;
            isUpdatingFollow = false;
            followButton.setEnabled(true);
            updateFollowButtonUI();
            Toast.makeText(this, "Unfollowed " + peerNameValue, Toast.LENGTH_SHORT).show();
        }).addOnFailureListener(e -> {
            isUpdatingFollow = false;
            followButton.setEnabled(true);
            Toast.makeText(this, "Failed to unfollow user", Toast.LENGTH_SHORT).show();
        });
    }

    private void createFollowNotification(User currentUser) {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        String notificationId = db.collection("notifications").document().getId();
        
        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setTriggeringUserId(myUid);
        notification.setTriggeringUserName(currentUser.getName());
        notification.setTriggeringUserAvatar(currentUser.getAvatar());
        notification.setTargetUserId(peerId);
        notification.setType("follow");
        notification.setTimestamp(new Date().getTime());
        notification.setRead(false);

        db.collection("notifications").document(notificationId)
            .set(notification)
            .addOnSuccessListener(aVoid -> {
                Log.d(TAG, "Follow notification created successfully");
            })
            .addOnFailureListener(e -> {
                Log.e(TAG, "Error creating follow notification: " + e.getMessage());
            });
    }

    @Override
    protected void onDestroy() {
        disconnect();
        super.onDestroy();
    }
}
