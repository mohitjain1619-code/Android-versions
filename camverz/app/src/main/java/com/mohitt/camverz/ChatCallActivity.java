package com.mohitt.camverz;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.ImageView;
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

public class ChatCallActivity extends AppCompatActivity {

    private static final String TAG = "ChatCallActivity";
    private static final int PERMISSION_REQ = 101;

    private RelativeLayout layoutOutgoing, layoutIncoming, layoutActive;
    private SurfaceViewRenderer localView, remoteView;
    private ImageView btnMute, btnSwitch, btnEndActive, btnEndOutgoing, btnReject, btnAccept;
    private TextView callTimerText;
    
    // UI - Incoming/Outgoing
    private CircleImageView incomingAvatar, outgoingAvatar, activeAvatar;
    private TextView incomingName, outgoingName, activeName, outgoingStatus;

    private boolean isMuted = false;
    private boolean isCameraSwitching = false;
    private boolean isVideoCall = true;
    private boolean isCaller = false;
    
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

        currentUserId = FirebaseAuth.getInstance().getUid();
        socket = SocketManager.getInstance();

        targetUserId = getIntent().getStringExtra("targetUserId");
        targetUserName = getIntent().getStringExtra("targetUserName");
        targetUserAvatar = getIntent().getStringExtra("targetUserAvatar");
        isVideoCall = getIntent().getBooleanExtra("isVideoCall", true);
        isCaller = getIntent().getBooleanExtra("isCaller", false);
        
        // Generate a unique room name for this specific call pair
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
            // Wait for accept click to start WebRTC
        }
    }

    private void initUI() {
        layoutOutgoing = findViewById(R.id.layout_outgoing);
        layoutIncoming = findViewById(R.id.layout_incoming);
        layoutActive = findViewById(R.id.layout_active);
        
        localView = findViewById(R.id.local_view_renderer);
        remoteView = findViewById(R.id.remote_view_renderer);
        
        btnMute = findViewById(R.id.btn_mute);
        btnSwitch = findViewById(R.id.btn_switch_camera);
        btnEndActive = findViewById(R.id.btn_end_call_active);
        
        btnEndOutgoing = findViewById(R.id.btn_end_call_outgoing);
        btnReject = findViewById(R.id.btn_reject_call);
        btnAccept = findViewById(R.id.btn_accept_call);
        
        incomingAvatar = findViewById(R.id.incoming_avatar);
        outgoingAvatar = findViewById(R.id.outgoing_avatar);
        activeAvatar = findViewById(R.id.active_avatar);
        
        incomingName = findViewById(R.id.incoming_name);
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
             // In a real app, use Glide to load URL or Resource ID
             // For now, assume resource ID string logic if applicable, or placeholder
             try {
                 int resId = getResources().getIdentifier(targetUserAvatar, "drawable", getPackageName());
                 if (resId != 0) {
                     placeholder = resId;
                 }
             } catch (Exception e) {}
        }
        
        Glide.with(this).load(placeholder).into(incomingAvatar);
        Glide.with(this).load(placeholder).into(outgoingAvatar);
        Glide.with(this).load(placeholder).into(activeAvatar);

        // Click Listeners
        btnEndOutgoing.setOnClickListener(v -> endCall());
        btnReject.setOnClickListener(v -> {
            emitCallRejected();
            endCall();
        });
        btnAccept.setOnClickListener(v -> {
            checkPermissionsAndStart();
        });
        
        btnEndActive.setOnClickListener(v -> endCall());
        btnMute.setOnClickListener(v -> toggleMute());
        btnSwitch.setOnClickListener(v -> switchCamera());
        
        startPulseAnimation(outgoingAvatar);
        startPulseAnimation(incomingAvatar);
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
        
        // Notify user about call
        emitStartCall();
    }

    private void showIncomingUI() {
        layoutOutgoing.setVisibility(View.GONE);
        layoutIncoming.setVisibility(View.VISIBLE);
        layoutActive.setVisibility(View.GONE);
    }

    private void showActiveUI() {
        runOnUiThread(() -> {
            layoutOutgoing.setVisibility(View.GONE);
            layoutIncoming.setVisibility(View.GONE);
            layoutActive.setVisibility(View.VISIBLE);
            
            callStartTime = System.currentTimeMillis();
            timerHandler.post(timerRunnable);
            
            if (!isVideoCall) {
                // Hide video views or show avatar instead for voice only
                localView.setVisibility(View.GONE);
                // Maybe keep remote view black or show avatar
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
                PeerConnectionFactory.InitializationOptions.builder(this)
                        .createInitializationOptions();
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

        // Create Audio Track
        AudioSource audioSource = factory.createAudioSource(new MediaConstraints());
        localAudioTrack = factory.createAudioTrack("ARDAMSa0", audioSource);

        // Create Video Track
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
            // If I am the receiver and I just accepted, notify the caller I am ready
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

            @Override public void onSignalingChange(PeerConnection.SignalingState signalingState) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState iceConnectionState) {}
            @Override public void onIceConnectionReceivingChange(boolean b) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState iceGatheringState) {}
            @Override public void onIceCandidatesRemoved(IceCandidate[] iceCandidates) {}
            @Override public void onAddStream(MediaStream mediaStream) {}
            @Override public void onRemoveStream(MediaStream mediaStream) {}
            @Override public void onDataChannel(DataChannel dataChannel) {}
            @Override public void onRenegotiationNeeded() {}
            @Override public void onAddTrack(RtpReceiver rtpReceiver, MediaStream[] mediaStreams) {}
        });

        if (localAudioTrack != null) peerConnection.addTrack(localAudioTrack);
        if (localVideoTrack != null) peerConnection.addTrack(localVideoTrack);
    }
    
    // --- Socket & Signaling ---

    private void setupSocketListeners() {
        // Remove duplicate listeners
        socket.off("private-call-accepted");
        socket.off("private-call-rejected");
        socket.off("receive-private-offer");
        socket.off("receive-private-answer");
        socket.off("receive-private-ice");
        socket.off("private-call-ended");

        socket.on("private-call-accepted", args -> {
            runOnUiThread(() -> {
                startRingingAnimation(); // Actually, should stop ringing and connect
                showActiveUI();
                createOffer(); // Initiate the WebRTC handshake
            });
        });
        
        socket.on("private-call-rejected", args -> {
            runOnUiThread(() -> {
                Toast.makeText(this, "Call Rejected", Toast.LENGTH_SHORT).show();
                finish();
            });
        });

        socket.on("receive-private-offer", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String sdpStr = data.getString("offer");
                SessionDescription sdp = new SessionDescription(SessionDescription.Type.OFFER, sdpStr);
                peerConnection.setRemoteDescription(new SimpleSdpObserver(), sdp);
                createAnswer();
            } catch (Exception e) { e.printStackTrace(); }
        });

        socket.on("receive-private-answer", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String sdpStr = data.getString("answer");
                SessionDescription sdp = new SessionDescription(SessionDescription.Type.ANSWER, sdpStr);
                peerConnection.setRemoteDescription(new SimpleSdpObserver(), sdp);
            } catch (Exception e) { e.printStackTrace(); }
        });

        socket.on("receive-private-ice", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                IceCandidate candidate = new IceCandidate(
                        data.getString("sdpMid"),
                        data.getInt("sdpMLineIndex"),
                        data.getString("candidate")
                );
                peerConnection.addIceCandidate(candidate);
            } catch (Exception e) { e.printStackTrace(); }
        });
        
        socket.on("private-call-ended", args -> {
            runOnUiThread(() -> {
                Toast.makeText(this, "Call Ended", Toast.LENGTH_SHORT).show();
                finish();
            });
        });
    }

    private void emitStartCall() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("callerId", currentUserId);
            obj.put("targetId", targetUserId);
            obj.put("isVideo", isVideoCall);
            obj.put("room", roomName);
            // In a real app, you'd send name/avatar here too so the receiver can show it
            obj.put("callerName", "User"); // Replace with actual name if available
            socket.emit("start-private-call", obj);
        } catch (JSONException e) { e.printStackTrace(); }
    }
    
    private void emitCallAccepted() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("callerId", targetUserId); // Notify the caller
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
            public void onCreateSuccess(SessionDescription sessionDescription) {
                peerConnection.setLocalDescription(new SimpleSdpObserver(), sessionDescription);
                try {
                    JSONObject obj = new JSONObject();
                    obj.put("offer", sessionDescription.description);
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
            public void onCreateSuccess(SessionDescription sessionDescription) {
                peerConnection.setLocalDescription(new SimpleSdpObserver(), sessionDescription);
                 try {
                    JSONObject obj = new JSONObject();
                    obj.put("answer", sessionDescription.description);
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
        btnMute.setAlpha(isMuted ? 0.5f : 1.0f);
    }
    
    private void switchCamera() {
        if (videoCapturer instanceof CameraVideoCapturer && !isCameraSwitching) {
            isCameraSwitching = true;
            ((CameraVideoCapturer) videoCapturer).switchCamera(new CameraVideoCapturer.CameraSwitchHandler() {
                @Override
                public void onCameraSwitchDone(boolean b) { isCameraSwitching = false; }
                @Override
                public void onCameraSwitchError(String s) { isCameraSwitching = false; }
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
        if (peerConnection != null) {
            peerConnection.close();
            peerConnection = null;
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
        if (eglBase != null) {
            eglBase.release();
            eglBase = null;
        }
        socket.off("receive-private-offer");
        socket.off("receive-private-answer");
        socket.off("receive-private-ice");
        socket.off("private-call-accepted");
        socket.off("private-call-rejected");
        socket.off("private-call-ended");
    }

    @Override
    protected void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    private static class SimpleSdpObserver implements SdpObserver {
        @Override public void onCreateSuccess(SessionDescription sessionDescription) {}
        @Override public void onSetSuccess() {}
        @Override public void onCreateFailure(String s) {}
        @Override public void onSetFailure(String s) {}
    }
}
