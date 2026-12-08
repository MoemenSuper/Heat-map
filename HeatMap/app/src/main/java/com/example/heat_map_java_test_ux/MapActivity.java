package com.example.heat_map_java_test_ux;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PointF;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.ChildEventListener;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.google.maps.android.SphericalUtil;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryCollection;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.MultiPolygon;
import org.locationtech.jts.geom.LinearRing;
import org.maplibre.geojson.Feature;
import org.maplibre.android.MapLibre;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.android.location.LocationComponent;
import org.maplibre.android.location.LocationComponentActivationOptions;
import org.maplibre.android.location.LocationComponentOptions;
import org.maplibre.android.location.modes.RenderMode;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.FillLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.sources.GeoJsonSource;

public class MapActivity extends AppCompatActivity {

    private static final String TAG = "MapActivity";
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1;
    private static final int ACTIVITY_RECOGNITION_PERMISSION_REQUEST_CODE = 2;
    private static final String CHANNEL_ID_LAND = "land_takeover_channel";
    private static final float DEFAULT_ZOOM = 16f;
    private static final float PLACE_SEARCH_ZOOM = 12.6f;
    private static final float MAX_LOCATION_ACCURACY_METERS = 35f;
    private static final double MIN_SIGNIFICANT_LAND_LOSS_M2 = 100.0;
    private static final double VIEWPORT_RENDER_PADDING_DEGREES = 0.35;
    private static final long TERRITORY_REDRAW_DEBOUNCE_MS = 180L;
    private static final long TRACKING_POLYLINE_UPDATE_THROTTLE_MS = 550L;
    private static final long TRACKING_CAMERA_UPDATE_THROTTLE_MS = 1800L;
    private static final int PLACE_SEARCH_MIN_QUERY_LENGTH = 2;
    private static final int PLACE_SEARCH_MAX_RESULTS = 6;
    private static final long PLACE_SEARCH_DEBOUNCE_MS = 350L;

    // MapLibre view and map instance; Google Maps references remain temporarily.
    private MapView mapView;
    private MapLibreMap mapLibreMap;
    private Style mapStyle;

    // One GeoJSON source stores all saved Firebase territories.
    private static final String TERRITORY_SOURCE_ID = "saved-territories";
    private static final String TERRITORY_FILL_LAYER_ID = "territory-fills";
    private static final String TERRITORY_LINE_LAYER_ID = "territory-borders";

    // Dedicated source and layer for the path recorded during a session.
    private static final String ACTIVE_PATH_SOURCE_ID = "active-tracking-path";
    private static final String ACTIVE_PATH_LAYER_ID = "active-tracking-line";

    private GeoJsonSource territoriesSource;
    private GeoJsonSource activePathSource;
    private FusedLocationProviderClient fusedLocationClient;
    private DatabaseReference mDatabase;
    private DatabaseReference mUserRef;
    private DatabaseReference mAllUsersRef;
    private FirebaseAuth mAuth;

    private boolean hasCenteredOnUserLocation = false;
    private boolean sessionRunning = false;
    private boolean followUserCamera = true;

    private TextView chipSteps;
    private TextView chipDistance;
    private TextView chipArea;
    private MaterialButton sessionButton;
    private FrameLayout loadingOverlay;
    private AutoCompleteTextView placeSearchInput;
    private ArrayAdapter<String> placeSearchAdapter;
    private MaterialCardView placeSearchCard;
    private android.widget.ImageView searchIconTrigger;

    private RunEdgeGlowView edgeGlowOverlay;

    private final List<LatLng> trackedPath = new ArrayList<>();
    private final List<PlaceSuggestion> placeSuggestions = new ArrayList<>();

    private Location lastAcceptedLocation;
    private float totalDistanceMeters = 0f;
    private final Handler placeSearchHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService geocodeExecutor = Executors.newSingleThreadExecutor();
    private Runnable pendingSearchRunnable;
    private int latestPlaceQueryToken = 0;
    private boolean suppressPlaceSearchWatcher = false;
    private long lastPolylineUiUpdateMs = 0L;
    private long lastCameraUiUpdateMs = 0L;

    private int currentSessionSteps = 0;
    private TrackingService trackingService;

    // Tracks whether this Activity has requested a service binding.
    private boolean isBindingRequested = false;

    // Remembers a stop request made before the service connection is established.
    private boolean pendingStop = false;

    // Resume the Start action after the user grants location permission.
    private boolean pendingStartAfterPermission = false;
    private boolean sessionInvalidatedByAntiCheat = false;
    private String antiCheatReason = null;

    private ValueEventListener usersListener;
    private ValueEventListener territoriesListener;
    private ValueEventListener userColorListener;
    private ChildEventListener territoryWatchdogListener;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            TrackingService.LocalBinder binder = (TrackingService.LocalBinder) service;
            trackingService = binder.getService();

            // Honor a stop request that arrived before Android connected the service.
            if (pendingStop) {
                pendingStop = false;
                trackingService.stopTracking();
                return;
            }

            trackingService.setLocationUpdateListener(new TrackingService.LocationUpdateListener() {
                @Override
                public void onLocationUpdate(Location location) {
                    consumeTrackingLocation(location);
                }

                @Override
                public void onStepsUpdate(int steps) {
                    currentSessionSteps = steps;
                    runOnUiThread(() -> {
                        if (chipSteps != null) {
                            chipSteps.setText(String.valueOf(steps));
                        }
                    });
                }

                @Override
                public void onCheatingDetected(String reason) {
                    runOnUiThread(() -> {
                        sessionInvalidatedByAntiCheat = true;
                        antiCheatReason = reason;
                        stopTrackingSession();
                    });
                }
            });
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            // The service connection is no longer valid.
            // Android may reconnect this ServiceConnection later.
            trackingService = null;
        }
    };
    private static final float CLOSE_PATH_RADIUS_METERS = 50f;

    private final GeometryFactory geometryFactory = new GeometryFactory();
    private final Map<String, String> userColors = new HashMap<>();
    private final Map<String, String> userNames = new HashMap<>();
    private final Map<String, Double> myTerritoryAreas = new HashMap<>();
    private DataSnapshot lastTerritoriesSnapshot;
    private String currentUserColor = "#FF5A1F";
    private String lastRenderedTerritoryFingerprint = "";

    private static class PlaceSuggestion {
        final String label;
        final LatLng latLng;

        PlaceSuggestion(String label, LatLng latLng) {
            this.label = label;
            this.latLng = latLng;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Initialize MapLibre before Android inflates the XML MapView.
        MapLibre.getInstance(this);

        setContentView(R.layout.activity_map);

        mapView = findViewById(R.id.map);
        mapView.onCreate(savedInstanceState);

        createLandTakeoverNotificationChannel();
        loadingOverlay = findViewById(R.id.loading_overlay);
        loadingOverlay.setVisibility(View.VISIBLE);
        edgeGlowOverlay = findViewById(R.id.edge_glow_overlay);
        if (edgeGlowOverlay != null) edgeGlowOverlay.setVisibility(View.GONE);

        mAuth = FirebaseAuth.getInstance();
        FirebaseUser currentUser = mAuth.getCurrentUser();

        if (currentUser == null) {
            finish();
            return;
        }

        String dbUrl = "https://heatmap-48e81-default-rtdb.europe-west1.firebasedatabase.app/";
        mDatabase = FirebaseDatabase.getInstance(dbUrl).getReference("territories");
        mUserRef = FirebaseDatabase.getInstance(dbUrl).getReference("users")
                .child(currentUser.getUid());
        mAllUsersRef = FirebaseDatabase.getInstance(dbUrl).getReference("users");

        checkIfUsernameSet();

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        setupPreviewControls();
        setupPlaceSearchControl();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            checkActivityRecognitionPermission();
        }

        // Load the OpenFreeMap style once the native map is ready.
        mapView.getMapAsync(map -> {
            mapLibreMap = map;

            // Keep the MapLibre compass available for resetting the map to north.
            mapLibreMap.getUiSettings().setCompassEnabled(true);
            map.setStyle(
                    new Style.Builder()
                            .fromUri("https://tiles.openfreemap.org/styles/liberty"),
                    style -> {
            mapStyle = style;
                        // Remove visual clutter while preserving useful map labels.
                        removeUnnecessaryMapLayers(style);
                        // Close the search bar when the user taps the map.
                        mapLibreMap.addOnMapClickListener(point -> {
    if (placeSearchInput.getVisibility() == View.VISIBLE) {
        collapseSearchBar();
    }

    // Find a saved territory under the tapped screen position.
    try {
        PointF screenPoint =
                mapLibreMap.getProjection().toScreenLocation(point);

        List<Feature> tappedFeatures =
                mapLibreMap.queryRenderedFeatures(
                        screenPoint,
                        new String[]{TERRITORY_FILL_LAYER_ID}
                );

        if (!tappedFeatures.isEmpty()) {
            showTerritoryDetails(tappedFeatures.get(0));
            return true;
        }
    } catch (Exception e) {
        Log.e(TAG, "Territory selection failed", e);
    }

    return false;
});

                        // Create the territory source and layers after the style loads.
                        initializeTerritoryLayers(style);

                        // Register the tracking color listener after source creation.
                        setupTrackingPathOverlay();

                        // Start Firebase listeners after the GeoJSON source is ready.
                        loadInitialData();
                        setupTerritoryWatchdog();

                        // Request location after MapLibre is ready.
                        enableMyLocation();

                        Log.d(TAG, "MapLibre style loaded successfully");
                        loadingOverlay.setVisibility(View.GONE);
                    });
        });
    }

    // Removes POI, transit, airport, and directional symbols from the base map.
    private void removeUnnecessaryMapLayers(@NonNull Style style) {
        String[] layerIds = {
                "poi_r20",
                "poi_r7",
                "poi_r1",
                "poi_transit",
                "airport",
                "road_one_way_arrow",
                "road_one_way_arrow_opposite",
                "highway-shield-non-us",
                "highway-shield-us-interstate",
                "road_shield_us"
        };

        for (String layerId : layerIds) {
            // Check that the layer exists before attempting to remove it.
            if (style.getLayer(layerId) != null) {
                style.removeLayer(layerId);
                Log.d(TAG, "Removed map clutter layer: " + layerId);
            }
        }
    }
    private void createLandTakeoverNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID_LAND,
                    "Land Takeovers", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Get notified when significant parts of your land are taken.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null)
                manager.createNotificationChannel(channel);
        }
    }

    private void setupTerritoryWatchdog() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null)
            return;

        if (territoryWatchdogListener != null)
            mDatabase.removeEventListener(territoryWatchdogListener);

        territoryWatchdogListener = new ChildEventListener() {
            @Override
            public void onChildChanged(@NonNull DataSnapshot snapshot, String prevChildKey) {
                Territory territory = snapshot.getValue(Territory.class);
                if (territory != null && territory.userId.equals(currentUser.getUid())) {
                    Double prevArea = myTerritoryAreas.get(snapshot.getKey());
                    if (prevArea != null) {
                        double loss = prevArea - territory.area;
                        if (loss >= MIN_SIGNIFICANT_LAND_LOSS_M2) {
                            sendLandLossNotification(loss);
                        }
                    }
                    myTerritoryAreas.put(snapshot.getKey(), territory.area);
                }
            }

            @Override
            public void onChildAdded(@NonNull DataSnapshot s, String p) {
                Territory t = s.getValue(Territory.class);
                if (t != null && t.userId.equals(currentUser.getUid()))
                    myTerritoryAreas.put(s.getKey(), t.area);
            }

            @Override
            public void onChildRemoved(@NonNull DataSnapshot s) {
                myTerritoryAreas.remove(s.getKey());
            }

            @Override
            public void onChildMoved(@NonNull DataSnapshot s, String p) {
            }

            @Override
            public void onCancelled(@NonNull DatabaseError e) {
            }
        };
        mDatabase.addChildEventListener(territoryWatchdogListener);
    }

    private void sendLandLossNotification(double lossM2) {
        String msg = String.format(Locale.US, "Alert! You just lost %.0f m² of territory!", lossM2);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID_LAND)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Territory Lost")
                .setContentText(msg)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true);

        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManagerCompat.from(this).notify((int) System.currentTimeMillis(), builder.build());
        }
    }

    private void checkIfUsernameSet() {
        mUserRef.child("username").get().addOnSuccessListener(snapshot -> {
            if (!snapshot.exists() || snapshot.getValue(String.class) == null
                    || snapshot.getValue(String.class).isEmpty()) {
                showUsernameDialog();
            }
        });
    }

    private void showUsernameDialog() {
        final AutoCompleteTextView input = new AutoCompleteTextView(this);
        input.setHint("Enter Username");
        input.setPadding(48, 32, 48, 32);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Set Username")
                .setMessage("Choose a name for the leaderboard.")
                .setView(input)
                .setCancelable(false)
                .setPositiveButton("Save", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty())
                        mUserRef.child("username").setValue(name);
                    else
                        showUsernameDialog();
                })
                .show();
    }

    private void setupPlaceSearchControl() {
        placeSearchCard = findViewById(R.id.place_search_card);
        placeSearchInput = findViewById(R.id.place_search_input);
        searchIconTrigger = findViewById(R.id.search_icon_trigger);

        if (placeSearchInput == null || placeSearchCard == null)
            return;

        placeSearchAdapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, new ArrayList<>());
        placeSearchInput.setAdapter(placeSearchAdapter);
        placeSearchInput.setThreshold(PLACE_SEARCH_MIN_QUERY_LENGTH);

        searchIconTrigger.setOnClickListener(v -> expandSearchBar());
        placeSearchCard.setOnClickListener(v -> expandSearchBar());

        placeSearchInput.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                collapseSearchBar();
            }
        });

        placeSearchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable editable) {
                if (suppressPlaceSearchWatcher)
                    return;
                requestPlaceSuggestions(editable == null ? "" : editable.toString());
            }
        });

        placeSearchInput.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= placeSuggestions.size())
                return;
            focusMapOnSuggestion(placeSuggestions.get(position));
            collapseSearchBar();
        });

        placeSearchInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean isSearchAction = actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getAction() == KeyEvent.ACTION_DOWN
                            && event.getKeyCode() == KeyEvent.KEYCODE_ENTER);

            if (!isSearchAction)
                return false;

            String query = v.getText() == null ? "" : v.getText().toString().trim();
            if (!query.isEmpty()) {
                performDirectPlaceSearch(query);
            }
            collapseSearchBar();
            return true;
        });
    }

    private void expandSearchBar() {
        if (placeSearchInput.getVisibility() == View.VISIBLE)
            return;

        TransitionManager.beginDelayedTransition((ViewGroup) placeSearchCard.getParent(),
                new AutoTransition().setDuration(250));

        placeSearchInput.setVisibility(View.VISIBLE);
        placeSearchInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null)
            imm.showSoftInput(placeSearchInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void collapseSearchBar() {
        if (placeSearchInput.getVisibility() == View.GONE)
            return;

        TransitionManager.beginDelayedTransition((ViewGroup) placeSearchCard.getParent(),
                new AutoTransition().setDuration(250));

        placeSearchInput.setVisibility(View.GONE);
        placeSearchInput.setText("");
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null)
            imm.hideSoftInputFromWindow(placeSearchInput.getWindowToken(), 0);
    }

    private void requestPlaceSuggestions(String rawQuery) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        if (query.length() < PLACE_SEARCH_MIN_QUERY_LENGTH) {
            clearPlaceSuggestions();
            return;
        }

        if (!Geocoder.isPresent()) {
            clearPlaceSuggestions();
            return;
        }

        if (pendingSearchRunnable != null) {
            placeSearchHandler.removeCallbacks(pendingSearchRunnable);
        }

        int token = ++latestPlaceQueryToken;
        pendingSearchRunnable = () -> geocodeExecutor.execute(() -> {
            List<PlaceSuggestion> suggestions = geocodeToSuggestions(query, PLACE_SEARCH_MAX_RESULTS);
            runOnUiThread(() -> {
                if (isFinishing() || token != latestPlaceQueryToken)
                    return;
                updatePlaceSuggestionDropdown(suggestions);
            });
        });
        placeSearchHandler.postDelayed(pendingSearchRunnable, PLACE_SEARCH_DEBOUNCE_MS);
    }

    private void performDirectPlaceSearch(String query) {
        if (!Geocoder.isPresent())
            return;

        int token = ++latestPlaceQueryToken;
        geocodeExecutor.execute(() -> {
            List<PlaceSuggestion> suggestions = geocodeToSuggestions(query, 1);
            runOnUiThread(() -> {
                if (isFinishing() || token != latestPlaceQueryToken)
                    return;
                if (suggestions.isEmpty()) {
                    Toast.makeText(this, "No results found", Toast.LENGTH_SHORT).show();
                    return;
                }
                focusMapOnSuggestion(suggestions.get(0));
            });
        });
    }

    private List<PlaceSuggestion> geocodeToSuggestions(String query, int limit) {
        List<PlaceSuggestion> results = new ArrayList<>();
        Set<String> seenLabels = new HashSet<>();

        try {
            Geocoder geocoder = new Geocoder(this, Locale.getDefault());
            List<Address> addresses = geocoder.getFromLocationName(query, limit);
            if (addresses == null)
                return results;

            for (Address address : addresses) {
                if (address == null || !address.hasLatitude() || !address.hasLongitude())
                    continue;
                String label = buildAddressLabel(address);
                if (label.isEmpty() || seenLabels.contains(label))
                    continue;
                seenLabels.add(label);
                results.add(new PlaceSuggestion(label, new LatLng(address.getLatitude(), address.getLongitude())));
            }
        } catch (IOException | IllegalArgumentException e) {
            Log.w(TAG, "Place search failed", e);
        }
        return results;
    }

    private String buildAddressLabel(Address address) {
        List<String> parts = new ArrayList<>();
        addAddressPart(parts, address.getLocality());
        addAddressPart(parts, address.getSubAdminArea());
        addAddressPart(parts, address.getAdminArea());
        addAddressPart(parts, address.getCountryName());
        return String.join(", ", parts);
    }

    private void addAddressPart(List<String> list, String part) {
        if (part != null && !part.isEmpty())
            list.add(part);
    }

    private void clearPlaceSuggestions() {
        placeSuggestions.clear();
        placeSearchAdapter.clear();
        placeSearchAdapter.notifyDataSetChanged();
    }

    private void updatePlaceSuggestionDropdown(List<PlaceSuggestion> suggestions) {
        placeSuggestions.clear();
        placeSuggestions.addAll(suggestions);

        List<String> labels = new ArrayList<>();
        for (PlaceSuggestion s : suggestions)
            labels.add(s.label);

        suppressPlaceSearchWatcher = true;
        placeSearchAdapter.clear();
        placeSearchAdapter.addAll(labels);
        placeSearchAdapter.notifyDataSetChanged();
        suppressPlaceSearchWatcher = false;

        if (!labels.isEmpty() && placeSearchInput.hasFocus()) {
            placeSearchInput.showDropDown();
        }
    }

    private void focusMapOnSuggestion(PlaceSuggestion suggestion) {
        // Search must control the visible MapLibre map, not the legacy Google Maps instance.
        if (mapLibreMap == null || suggestion == null || suggestion.latLng == null) {
            Toast.makeText(this, "Map is not ready yet", Toast.LENGTH_SHORT).show();
            return;
        }

        // Stop delayed location updates from pulling the camera away from the searched city.
        followUserCamera = false;
        hasCenteredOnUserLocation = true;

        org.maplibre.android.geometry.LatLng target =
                new org.maplibre.android.geometry.LatLng(
                        suggestion.latLng.latitude,
                        suggestion.latLng.longitude
                );

        // Animate smoothly to the selected city.
        mapLibreMap.animateCamera(
                org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                        target, PLACE_SEARCH_ZOOM),
                1400
        );
    }



    private void initializeTerritoryLayers(@NonNull Style style) {
        // Start with an empty GeoJSON FeatureCollection.
        String emptyGeoJson = "{\"type\":\"FeatureCollection\",\"features\":[]}";

        territoriesSource = new GeoJsonSource(TERRITORY_SOURCE_ID, emptyGeoJson);
        style.addSource(territoriesSource);

        // Feature properties determine each territory's individual colors.
        FillLayer fillLayer = new FillLayer(
                TERRITORY_FILL_LAYER_ID,
                TERRITORY_SOURCE_ID
        );

        fillLayer.setProperties(
                org.maplibre.android.style.layers.PropertyFactory
                        .fillColor(Expression.get("fillColor")),
                org.maplibre.android.style.layers.PropertyFactory.fillOpacity(0.39f),
                org.maplibre.android.style.layers.PropertyFactory.fillAntialias(true)
        );

        style.addLayer(fillLayer);

        LineLayer lineLayer = new LineLayer(
                TERRITORY_LINE_LAYER_ID,
                TERRITORY_SOURCE_ID
        );

        lineLayer.setProperties(
                org.maplibre.android.style.layers.PropertyFactory
                        .lineColor(Expression.get("strokeColor")),
                org.maplibre.android.style.layers.PropertyFactory.lineWidth(2.5f)
        );

        style.addLayer(lineLayer);

        // Create a separate GeoJSON source for the live tracking path.
        activePathSource = new GeoJsonSource(
                ACTIVE_PATH_SOURCE_ID,
                emptyGeoJson
        );
        style.addSource(activePathSource);

        LineLayer activePathLayer = new LineLayer(
                ACTIVE_PATH_LAYER_ID,
                ACTIVE_PATH_SOURCE_ID
        );

        activePathLayer.setProperties(
                org.maplibre.android.style.layers.PropertyFactory
                        .lineColor(Expression.get("strokeColor")),
                org.maplibre.android.style.layers.PropertyFactory.lineWidth(5f)
        );

        // Keep the active path above the saved territory layers.
        style.addLayer(activePathLayer);
    }

    private void loadInitialData() {

        // Remove previous listeners before attaching replacements.
        if (usersListener != null) {
            mAllUsersRef.removeEventListener(usersListener);
        }

        usersListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                userColors.clear();
                userNames.clear();

                for (DataSnapshot ds : snapshot.getChildren()) {
                    String uid = ds.getKey();
                    String color = ds.child("territoryColor").getValue(String.class);
                    String name = ds.child("username").getValue(String.class);

                    if (uid != null) {
                        if (color != null) {
                            userColors.put(uid, color);
                        }
                        if (name != null) {
                            userNames.put(uid, name);
                        }
                    }
                }

                if (lastTerritoriesSnapshot != null) {
                    renderTerritories(lastTerritoriesSnapshot);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to load user colors", error.toException());
            }
        };

        mAllUsersRef.addValueEventListener(usersListener);

        if (territoriesListener != null) {
            mDatabase.removeEventListener(territoriesListener);
        }

        territoriesListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                lastTerritoriesSnapshot = snapshot;
                renderTerritories(snapshot);

                if (loadingOverlay.getVisibility() == View.VISIBLE) {
                    loadingOverlay.setVisibility(View.GONE);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to load territories", error.toException());
            }
        };

        mDatabase.addValueEventListener(territoriesListener);
    }
    private void renderTerritories(DataSnapshot snapshot) {
        if (territoriesSource == null || snapshot == null) {
            return;
        }

        // Include geometry and colors so changed territories are redrawn.
        StringBuilder fingerprint = new StringBuilder();

        for (DataSnapshot ds : snapshot.getChildren()) {
            Territory territory = ds.getValue(Territory.class);

            if (territory == null || territory.points == null
                    || territory.points.size() < 3) {
                continue;
            }

            fingerprint.append(ds.getKey()).append('|');
            fingerprint.append(userColors.getOrDefault(territory.userId, "#808080"))
                    .append('|');

            for (Territory.MyLatLng point : territory.points) {
                if (point != null) {
                    fingerprint.append(point.latitude).append(',')
                            .append(point.longitude).append(';');
                }
            }

            // Include holes because they change the visible polygon.
            if (territory.holes != null) {
                for (List<Territory.MyLatLng> hole : territory.holes) {
                    fingerprint.append("H:");

                    if (hole != null) {
                        for (Territory.MyLatLng point : hole) {
                            if (point != null) {
                                fingerprint.append(point.latitude).append(',')
                                        .append(point.longitude).append(';');
                            }
                        }
                    }
                }
            }

            fingerprint.append('#');
        }

        String currentFingerprint = fingerprint.toString();

        if (currentFingerprint.equals(lastRenderedTerritoryFingerprint)) {
            return;
        }

        try {
            String geoJson = buildTerritoriesGeoJson(snapshot);

            // Updating the source redraws both territory layers.
            territoriesSource.setGeoJson(geoJson);

            lastRenderedTerritoryFingerprint = currentFingerprint;

            Log.d(TAG, "Updated saved territories on MapLibre");
        } catch (Exception e) {
            Log.e(TAG, "Could not render territories", e);
        }
    }

    // Displays information about the territory selected on the map.
    private void showTerritoryDetails(Feature feature) {
        String owner = feature.getStringProperty("ownerName");
        Number areaValue = feature.getNumberProperty("area");
        String territoryColor = feature.getStringProperty("fillColor");

        double area = areaValue != null ? Math.max(0d, areaValue.doubleValue()) : 0d;

        // Use a compact unit for large territories.
        String formattedArea = area >= 1_000_000d
                ? String.format(Locale.US, "%.2f km²", area / 1_000_000d)
                : String.format(Locale.US, "%,.1f m²", area);

        View dialogView = getLayoutInflater().inflate(
                R.layout.dialog_territory_details, null
        );

        android.widget.TextView ownerView =
                dialogView.findViewById(R.id.territory_dialog_owner);
        android.widget.TextView areaView =
                dialogView.findViewById(R.id.territory_dialog_area);
        View accentView =
                dialogView.findViewById(R.id.territory_dialog_accent);
        com.google.android.material.button.MaterialButton closeButton =
                dialogView.findViewById(R.id.territory_dialog_close);

        ownerView.setText(
                owner != null && !owner.trim().isEmpty() ? owner : "Unknown player"
        );
        areaView.setText(formattedArea);

        // Match the popup accent to the territory's map color.
        int accentColor = Color.parseColor("#FF6A00");
        try {
            if (territoryColor != null && !territoryColor.trim().isEmpty()) {
                accentColor = Color.parseColor(territoryColor);
            }
        } catch (IllegalArgumentException ignored) {
            // Keep the default accent if the saved color is invalid.
        }

        android.graphics.drawable.GradientDrawable accentBackground =
                new android.graphics.drawable.GradientDrawable();
        accentBackground.setColor(accentColor);
        accentBackground.setCornerRadius(12f);
        accentView.setBackground(accentBackground);

        androidx.appcompat.app.AlertDialog dialog =
                new MaterialAlertDialogBuilder(this)
                        .setView(dialogView)
                        .create();

        closeButton.setOnClickListener(v -> dialog.dismiss());

        dialog.show();

        // Give the card room while keeping comfortable margins on smaller screens.
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(
                    android.R.color.transparent
            );
            int width = (int) (getResources().getDisplayMetrics().widthPixels * 0.88f);
            dialog.getWindow().setLayout(
                    width,
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT
            );
        }
    }
    private String buildTerritoriesGeoJson(DataSnapshot snapshot)
            throws JSONException {

        JSONObject collection = new JSONObject();
        JSONArray features = new JSONArray();

        collection.put("type", "FeatureCollection");

        for (DataSnapshot ds : snapshot.getChildren()) {
            Territory territory = ds.getValue(Territory.class);

            if (territory == null || territory.points == null
                    || territory.points.size() < 3) {
                continue;
            }

            JSONArray rings = new JSONArray();
            JSONArray outerRing = buildGeoJsonRing(territory.points);

            if (outerRing.length() < 4) {
                continue;
            }

            rings.put(outerRing);

            // GeoJSON represents holes as additional interior rings.
            if (territory.holes != null) {
                for (List<Territory.MyLatLng> hole : territory.holes) {
                    if (hole == null || hole.size() < 3) {
                        continue;
                    }

                    JSONArray holeRing = buildGeoJsonRing(hole);

                    if (holeRing.length() >= 4) {
                        rings.put(holeRing);
                    }
                }
            }

            JSONObject geometry = new JSONObject();
            geometry.put("type", "Polygon");
            geometry.put("coordinates", rings);

            String color = userColors.getOrDefault(territory.userId, "#808080");

            // Use a valid fallback if a stored user color is malformed.
            try {
                color = String.format(
                        Locale.US,
                        "#%06X",
                        0xFFFFFF & Color.parseColor(color)
                );
            } catch (IllegalArgumentException ignored) {
                color = "#808080";
            }

            JSONObject properties = new JSONObject();
            properties.put("fillColor", color);
            properties.put("strokeColor", color);

            // Keep territory ownership and statistics available when the polygon is tapped.
            properties.put("userId", territory.userId != null ? territory.userId : "");
            properties.put("ownerName", userNames.getOrDefault(
                    territory.userId,
                    "Unknown player"
            ));
            properties.put("area", territory.area);

            JSONObject feature = new JSONObject();
            feature.put("type", "Feature");
            feature.put("geometry", geometry);
            feature.put("properties", properties);

            features.put(feature);
        }

        collection.put("features", features);

        return collection.toString();
    }

    private JSONArray buildGeoJsonRing(List<Territory.MyLatLng> points)
            throws JSONException {

        JSONArray ring = new JSONArray();

        for (Territory.MyLatLng point : points) {
            if (point == null
                    || !Double.isFinite(point.latitude)
                    || !Double.isFinite(point.longitude)) {
                continue;
            }

            // GeoJSON uses longitude first, then latitude.
            JSONArray coordinate = new JSONArray();
            coordinate.put(point.longitude);
            coordinate.put(point.latitude);

            ring.put(coordinate);
        }

        if (ring.length() < 3) {
            return new JSONArray();
        }

        // Close the ring if Firebase did not store a repeated first point.
        JSONArray first = ring.getJSONArray(0);
        JSONArray last = ring.getJSONArray(ring.length() - 1);

        if (Double.compare(first.getDouble(0), last.getDouble(0)) != 0
                || Double.compare(first.getDouble(1), last.getDouble(1)) != 0) {
            JSONArray closingCoordinate = new JSONArray();
            closingCoordinate.put(first.getDouble(0));
            closingCoordinate.put(first.getDouble(1));
            ring.put(closingCoordinate);
        }

        return ring;
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapView.onResume();
    }

    @Override
    protected void onPause() {
        mapView.onPause();
        super.onPause();
    }

    private String buildTerritoryFingerprint(DataSnapshot snapshot) {
        StringBuilder fingerprint = new StringBuilder();

        TreeMap<String, String> sortedColors = new TreeMap<>(userColors);
        for (Map.Entry<String, String> entry : sortedColors.entrySet()) {
            fingerprint.append("c:")
                    .append(entry.getKey())
                    .append('=')
                    .append(entry.getValue())
                    .append(';');
        }

        for (DataSnapshot ds : snapshot.getChildren()) {
            String key = ds.getKey() == null ? "no-key" : ds.getKey();
            Territory territory = ds.getValue(Territory.class);

            fingerprint.append("t:")
                    .append(key)
                    .append('|');

            if (territory == null) {
                fingerprint.append("null;");
                continue;
            }

            fingerprint.append(territory.userId == null ? "no-user" : territory.userId)
                    .append('|')
                    .append(territory.timestamp)
                    .append('|')
                    .append(Math.round(territory.area * 10d))
                    .append('|');

            if (territory.points == null) {
                fingerprint.append("no-points;");
                continue;
            }

            fingerprint.append(territory.points.size()).append('|');
            for (Territory.MyLatLng point : territory.points) {
                long lat = Math.round(point.latitude * 1_000_000d);
                long lng = Math.round(point.longitude * 1_000_000d);
                fingerprint.append(lat).append(',').append(lng).append(';');
            }
            fingerprint.append('|');
        }

        return fingerprint.toString();
    }

    @Override
    protected void onStart() {
        super.onStart();
        mapView.onStart();

        // Record whether Android successfully registered this service binding.
        Intent intent = new Intent(this, TrackingService.class);
        isBindingRequested = bindService(intent, serviceConnection, BIND_AUTO_CREATE);

        if (!isBindingRequested) {
            Log.e("MapActivity", "Failed to bind to TrackingService");
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        mapView.onStop();

        // Detach the Activity listener before releasing the service binding.
        if (trackingService != null) {
            trackingService.setLocationUpdateListener(null);
            trackingService = null;
        }

        // Unbind even if onServiceConnected() never ran.
        if (isBindingRequested) {
            unbindService(serviceConnection);
            isBindingRequested = false;
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        mapView.onLowMemory();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mapView.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        mapView.onDestroy();
        super.onDestroy();
        if (usersListener != null)
            mAllUsersRef.removeEventListener(usersListener);
        if (territoriesListener != null)
            mDatabase.removeEventListener(territoriesListener);
        if (userColorListener != null)
            mUserRef.child("territoryColor").removeEventListener(userColorListener);
        if (territoryWatchdogListener != null)
            mDatabase.removeEventListener(territoryWatchdogListener);
        geocodeExecutor.shutdown();
    }

    private void setupPreviewControls() {
        chipSteps = findViewById(R.id.chip_steps);
        chipDistance = findViewById(R.id.chip_distance);
        chipArea = findViewById(R.id.chip_area);
        sessionButton = findViewById(R.id.session_button);
        MaterialCardView profileButton = findViewById(R.id.profile_button);
        MaterialCardView leaderboardButton = findViewById(R.id.leaderboard_button);

        profileButton.setOnClickListener(v -> startActivity(new Intent(MapActivity.this, ProfileActivity.class)));

        leaderboardButton
                .setOnClickListener(v -> startActivity(new Intent(MapActivity.this, LeaderboardActivity.class)));

        sessionButton.setOnClickListener(v -> {
            if (sessionRunning) {
                showEndSessionConfirmation();
            } else {
                startTrackingSession();
            }
        });

        MaterialCardView centerButton = findViewById(R.id.custom_center_button);
        if (centerButton != null) {
            centerButton.setOnClickListener(v -> {
                hasCenteredOnUserLocation = false;
                centerMapOnCurrentLocation();
            });
        }
    }

    private void showEndSessionConfirmation() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("End Session")
                .setMessage(
                        "Are you sure you want to end your run? If you have closed a path, your territory will be claimed.")
                .setPositiveButton("End Run", (dialog, which) -> stopTrackingSession())
                .setNegativeButton("Keep Going", null)
                .show();
    }

    private void setupTrackingPathOverlay() {
        // This Firebase listener does not depend on the obsolete Google Maps instance.
        if (userColorListener != null) {
            mUserRef.child("territoryColor").removeEventListener(userColorListener);
        }

        userColorListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    String savedColor = snapshot.getValue(String.class);
                    currentUserColor = savedColor == null ? "#FF5A1F" : savedColor;
                } else {
                    currentUserColor = "#FF5A1F";
                }

                refreshActivePathPolyline();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "Could not load tracking path color", error.toException());
            }
        };

        mUserRef.child("territoryColor").addValueEventListener(userColorListener);
    }

    private void refreshActivePathPolyline() {
        // The GeoJSON source becomes available after the MapLibre style loads.
        if (activePathSource == null) {
            return;
        }

        try {
            JSONObject collection = new JSONObject();
            JSONArray features = new JSONArray();

            collection.put("type", "FeatureCollection");

            // An empty collection clears the line outside an active session.
            if (sessionRunning && trackedPath.size() >= 2) {
                JSONArray coordinates = new JSONArray();

                for (LatLng point : trackedPath) {
                    JSONArray coordinate = new JSONArray();

                    // GeoJSON uses longitude first, then latitude.
                    coordinate.put(point.longitude);
                    coordinate.put(point.latitude);

                    coordinates.put(coordinate);
                }

                JSONObject geometry = new JSONObject();
                geometry.put("type", "LineString");
                geometry.put("coordinates", coordinates);

                JSONObject properties = new JSONObject();
                properties.put("strokeColor", currentUserColor);

                JSONObject feature = new JSONObject();
                feature.put("type", "Feature");
                feature.put("geometry", geometry);
                feature.put("properties", properties);

                features.put(feature);
            }

            collection.put("features", features);

            // Updating the source refreshes the MapLibre line.
            activePathSource.setGeoJson(collection.toString());

        } catch (JSONException e) {
            Log.e(TAG, "Could not update tracking path GeoJSON", e);
        }
    }


    // Activate MapLibre's native blue location indicator after permission is granted.
    @SuppressLint("MissingPermission")
    private void enableMapLibreLocationIndicator() {
        if (mapLibreMap == null || mapStyle == null) {
            return;
        }

        boolean hasFine = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarse = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (!hasFine && !hasCoarse) {
            return;
        }

        LocationComponent locationComponent = mapLibreMap.getLocationComponent();

        // Activate the component only once for the current map style.
        if (!locationComponent.isLocationComponentActivated()) {
            LocationComponentOptions options = LocationComponentOptions.builder(this)
                    .foregroundTintColor(Color.rgb(33, 150, 243))
                    .accuracyColor(Color.rgb(33, 150, 243))
                    .accuracyAlpha(0.25f)
                    .pulseEnabled(false)
                    .build();

            LocationComponentActivationOptions activationOptions =
                    LocationComponentActivationOptions.builder(this, mapStyle)
                            .locationComponentOptions(options)
                            .useDefaultLocationEngine(true)
                            .build();

            locationComponent.activateLocationComponent(activationOptions);
        }

        // NORMAL displays the blue dot without forcing the camera to follow it.
        locationComponent.setRenderMode(RenderMode.NORMAL);
        locationComponent.setLocationComponentEnabled(true);
    }

    // Request precise or approximate location access, then show the dot and center once.
    private void enableMyLocation() {
        boolean hasFine = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarse = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (hasFine || hasCoarse) {
            enableMapLibreLocationIndicator();
            centerMapOnCurrentLocation();
            checkActivityRecognitionPermission();
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[] {
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    },
                    LOCATION_PERMISSION_REQUEST_CODE);
        }
    }

    private void checkActivityRecognitionPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.ACTIVITY_RECOGNITION},
                        ACTIVITY_RECOGNITION_PERMISSION_REQUEST_CODE);
            }
        }
    }

    private void startTrackingSession() {
        // Wait for MapLibre and its tracking source, not the obsolete Google Maps object.
        if (mapLibreMap == null || mapStyle == null || activePathSource == null) {
            Toast.makeText(this, "Map is still loading. Please try again.", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean hasFineLocation = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;

        boolean hasCoarseLocation = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;

        // Approximate permission is accepted; the 35 m sample filter remains unchanged.
        if (!hasFineLocation && !hasCoarseLocation) {
            pendingStartAfterPermission = true;

            ActivityCompat.requestPermissions(
                    this,
                    new String[] {
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    },
                    LOCATION_PERMISSION_REQUEST_CODE
            );
            return;
        }

        // A new session cancels any stop request left by the previous session.
        pendingStop = false;

        sessionRunning = true;
        followUserCamera = true;
        sessionInvalidatedByAntiCheat = false;
        antiCheatReason = null;

        trackedPath.clear();
        totalDistanceMeters = 0f;
        currentSessionSteps = 0;
        lastAcceptedLocation = null;
        lastPolylineUiUpdateMs = 0L;

        updateTrackingStats();
        refreshActivePathPolyline();

        sessionButton.setText("STOP SESSION");


        Intent serviceIntent = new Intent(this, TrackingService.class);
        ContextCompat.startForegroundService(this, serviceIntent);
    }
    private void stopTrackingSession() {
        sessionRunning = false;
        followUserCamera = true;

        // Remember the stop request if the asynchronous service connection is pending.
        if (trackingService != null) {
            pendingStop = false;
            trackingService.stopTracking();
        } else {
            pendingStop = true;
        }

        Intent serviceIntent = new Intent(this, TrackingService.class);
        stopService(serviceIntent);

        sessionButton.setText("START SESSION");


        // sessionRunning is false, so this clears the MapLibre tracking line.
        refreshActivePathPolyline();

        if (sessionInvalidatedByAntiCheat) {
            trackedPath.clear();
            totalDistanceMeters = 0f;
            currentSessionSteps = 0;
            lastAcceptedLocation = null;
            updateTrackingStats();

            String reason = antiCheatReason == null
                    ? "vehicle movement detected"
                    : antiCheatReason;

            Toast.makeText(
                    this,
                    "Anti-Cheat: " + reason + " run canceled",
                    Toast.LENGTH_LONG).show();

            sessionInvalidatedByAntiCheat = false;
            antiCheatReason = null;
            return;
        }
        float sessionDistKm = totalDistanceMeters / 1000f;
        int sessionSteps = currentSessionSteps;
        double sessionAreaKm2 = 0;
        if (isPathClosed()) {
            // Calculate area without drawing a temporary polygon - Firebase will render the
            // actual territory
            double area = SphericalUtil.computeArea(trackedPath);
            sessionAreaKm2 = area / 1000000.0;
            if (area < 1000000.0) {
                chipArea.setText(String.format(Locale.US, "%.0f m²", area));
            } else {
                chipArea.setText(String.format(Locale.US, "%.1f km²", area / 1000000.0));
            }
            handleTerritoryClaim(area, trackedPath);
            updateUserDistanceStat();
        } else {
            Toast.makeText(this, "Path not closed. Move closer to start.", Toast.LENGTH_LONG).show();
        }
        updateUserStats();
        showSessionSummary(sessionDistKm, sessionSteps, sessionAreaKm2);
        trackedPath.clear();
        totalDistanceMeters = 0f;
        currentSessionSteps = 0;
        lastAcceptedLocation = null;
        updateTrackingStats();
    }

    // Display the completed session's distance, steps, and territory area.
    private void showSessionSummary(float distanceKm, int steps, double areaKm2) {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_session_summary, null);

        TextView tvDistance = dialogView.findViewById(R.id.summary_distance);
        TextView tvSteps = dialogView.findViewById(R.id.summary_steps);
        TextView tvArea = dialogView.findViewById(R.id.summary_area);
        MaterialButton closeBtn = dialogView.findViewById(R.id.summary_close_button);

        tvDistance.setText(String.format(Locale.US, "%.2f km", distanceKm));
        tvSteps.setText(String.valueOf(steps));
        tvArea.setText(String.format(Locale.US, "%.3f km²", areaKm2));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogView)
                .setCancelable(false)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        closeBtn.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }
    private void updateUserDistanceStat() {
        mUserRef.child("totalDistanceWalked").get().addOnSuccessListener(snapshot -> {
            double current = 0;
            if (snapshot.exists()) {
                Double val = snapshot.getValue(Double.class);
                if (val != null)
                    current = val;
            }
            mUserRef.child("totalDistanceWalked").setValue(current + totalDistanceMeters);
        });
    }

    private void updateUserStats() {
        if (totalDistanceMeters <= 0 && currentSessionSteps <= 0) return;

        Map<String, Object> updates = new HashMap<>();
        updates.put("totalDistanceWalked", ServerValue.increment(totalDistanceMeters));
        updates.put("totalSteps", ServerValue.increment(currentSessionSteps));
        mUserRef.updateChildren(updates);
    }

    private void handleTerritoryClaim(double area, List<LatLng> sessionPath) {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null)
            return;

        // Freeze the completed path before starting the asynchronous Firebase read.
        List<LatLng> claimPath = new ArrayList<>(sessionPath);

        if (claimPath.size() < 3 || claimPath.contains(null)) {
            Toast.makeText(this, "Invalid territory path. Claim canceled.", Toast.LENGTH_LONG).show();
            return;
        }

        Geometry newPolyJts = createJtsPolygon(claimPath);
        // Never award a raw path when geometry validation fails.
        if (newPolyJts == null || newPolyJts.isEmpty() || !newPolyJts.isValid()) {
            Toast.makeText(this, "Invalid territory shape. Claim canceled.", Toast.LENGTH_LONG).show();
            Log.w(TAG, "Territory claim rejected: invalid polygon");
            return;
        }

        // Recalculate area from the frozen path instead of trusting a stale argument.
        double claimArea = SphericalUtil.computeArea(claimPath);
        if (Double.isNaN(claimArea) || Double.isInfinite(claimArea) || claimArea <= 0) {
            Toast.makeText(this, "Invalid territory area. Claim canceled.", Toast.LENGTH_LONG).show();
            return;
        }

        mDatabase.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot dataSnapshot) {
                for (DataSnapshot snapshot : dataSnapshot.getChildren()) {
                    Territory other = snapshot.getValue(Territory.class);

                    // Ignore incomplete records and the current player's own territory.
                    if (other == null || other.points == null || other.userId == null
                            || other.userId.equals(currentUser.getUid())) {
                        continue;
                    }

                    captureTerritory(snapshot.getRef(), other, newPolyJts, currentUser);
                }

                // Save exactly the path validated above, even if tracking state changes
                // meanwhile.
                saveTerritoryToFirebase(claimPath, claimArea);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // DatabaseError is not a Throwable, so log its message explicitly.
                Log.e(TAG, "Territory claim canceled: " + error.getMessage());
                Toast.makeText(MapActivity.this,
                        "Could not claim territory. Please try again.",
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void subtractAndUpdateTerritory(DatabaseReference ref, Territory other,
            Geometry newPolyJts) {
        List<LatLng> otherPoints = new ArrayList<>();
        for (Territory.MyLatLng p : other.points)
            otherPoints.add(new LatLng(p.latitude, p.longitude));

        Geometry otherPolyJts = createJtsGeometryFromTerritory(other);
        if (otherPolyJts == null)
            return;

        Geometry cleanOther = otherPolyJts.buffer(0);
        Geometry cleanNew = newPolyJts.buffer(0);

        if (cleanOther.intersects(cleanNew)) {
            try {
                // Core subtraction logic: cleanOther.difference(cleanNew)
                Geometry difference = cleanOther.difference(cleanNew);

                // Calculate land loss and update victim stats
                double oldArea = other.area;
                double newArea = 0;

                if (difference.isEmpty() || difference.getArea() < 1e-10) {
                    // Territory completely consumed
                    ref.removeValue();
                } else {
                    // Territory partially consumed, update with new shape
                    newArea = calculateGeometryArea(difference);
                    applyGeometryToFirebase(ref, other, difference);
                }

                // Update victim's total area claimed stat for leaderboard
                double loss = oldArea - newArea;
                if (loss > 0) {
                    FirebaseDatabase.getInstance().getReference("users")
                            .child(other.userId).child("totalAreaClaimed")
                            .setValue(ServerValue.increment(-loss));
                }

            } catch (Exception e) {
                Log.e(TAG, "Territory subtraction failed", e);
            }
        }
    }

    private void captureTerritory(DatabaseReference ref, Territory victim,
            Geometry capturerPolyJts, FirebaseUser capturer) {
        List<LatLng> victimPoints = new ArrayList<>();
        for (Territory.MyLatLng p : victim.points)
            victimPoints.add(new LatLng(p.latitude, p.longitude));

        Geometry victimPolyJts = createJtsGeometryFromTerritory(victim);
        if (victimPolyJts == null)
            return;

        Geometry cleanVictim = victimPolyJts.buffer(0);
        Geometry cleanCapturer = capturerPolyJts.buffer(0);

        if (cleanVictim.intersects(cleanCapturer)) {
            try {
                // Calculate the intersection - this is what gets captured
                Geometry capturedPortion = cleanVictim.intersection(cleanCapturer);

                // Calculate what remains for the victim
                Geometry remaining = cleanVictim.difference(cleanCapturer);

                double oldArea = victim.area;
                double remainingArea = 0;

                // Handle what remains for the victim
                if (remaining.isEmpty() || remaining.getArea() < 1e-10) {
                    ref.removeValue();
                } else {
                    // Victim loses some territory
                    remainingArea = calculateGeometryArea(remaining);
                    applyGeometryToFirebase(ref, victim, remaining);
                }

                // Update victim's total area claimed stat for leaderboard
                double loss = oldArea - remainingArea;
                if (loss > 0) {
                    FirebaseDatabase.getInstance().getReference("users")
                            .child(victim.userId).child("totalAreaClaimed")
                            .setValue(ServerValue.increment(-loss));
                }

            } catch (Exception e) {
                Log.e(TAG, "Territory capture failed", e);
            }
        }
    }

    private List<LatLng> geometryToLatLngList(Geometry geometry) {
        List<LatLng> path = new ArrayList<>();
        if (geometry instanceof org.locationtech.jts.geom.Polygon) {
            Coordinate[] coords = ((org.locationtech.jts.geom.Polygon) geometry).getExteriorRing().getCoordinates();
            for (int i = 0; i < coords.length - 1; i++)
                path.add(new LatLng(coords[i].y, coords[i].x));
        } else if (geometry instanceof MultiPolygon || geometry instanceof GeometryCollection) {
            for (int i = 0; i < geometry.getNumGeometries(); i++) {
                path.addAll(geometryToLatLngList(geometry.getGeometryN(i)));
            }
        }
        return path;
    }

    private void applyGeometryToFirebase(DatabaseReference ref, Territory original, Geometry diff) {
        if (diff instanceof org.locationtech.jts.geom.Polygon) {
            updateTerritoryWithJtsPoly(ref, (org.locationtech.jts.geom.Polygon) diff);
        } else if (diff instanceof MultiPolygon || diff instanceof GeometryCollection) {
            ref.removeValue();
            for (int i = 0; i < diff.getNumGeometries(); i++) {
                Geometry g = diff.getGeometryN(i);
                if (g instanceof org.locationtech.jts.geom.Polygon && !g.isEmpty()) {
                    pushNewTerritoryFromJtsPoly(original.userId, original.userEmail,
                            (org.locationtech.jts.geom.Polygon) g);
                }
            }
        }
    }

    private void updateTerritoryWithJtsPoly(DatabaseReference ref,
            org.locationtech.jts.geom.Polygon poly) {

        // Convert the exterior boundary and all interior holes for Firebase.
        List<Territory.MyLatLng> points = jtsPolygonToMyLatLng(poly);
        List<List<Territory.MyLatLng>> holes = jtsPolygonHolesToMyLatLng(poly);

        if (points.size() < 3) {
            ref.removeValue();
            return;
        }

        // Calculate the real remaining area, excluding interior holes.
        double area = calculateGeometryArea(poly);

        // Persist all geometry fields. Null removes any stale holes from Firebase.
        ref.child("points").setValue(points);
        ref.child("holes").setValue(holes.isEmpty() ? null : holes);
        ref.child("area").setValue(area);
    }

    private void pushNewTerritoryFromJtsPoly(String userId, String email,
            org.locationtech.jts.geom.Polygon poly) {

        // Preserve both the exterior boundary and any interior holes.
        List<Territory.MyLatLng> points = jtsPolygonToMyLatLng(poly);
        List<List<Territory.MyLatLng>> holes = jtsPolygonHolesToMyLatLng(poly);

        if (points.size() < 3)
            return;

        // Exclude holes from the calculated territory area.
        double area = calculateGeometryArea(poly);

        // Use the Territory constructor that supports holes.
        Territory newTerritory = new Territory(
                userId,
                email,
                points,
                holes.isEmpty() ? null : holes,
                area,
                System.currentTimeMillis());

        mDatabase.push().setValue(newTerritory);
    }

    // Reconstruct a complete polygon, including any saved interior holes.
    private Geometry createJtsGeometryFromTerritory(Territory territory) {
        if (territory == null || territory.points == null)
            return null;

        List<LatLng> outer = myLatLngToLatLng(territory.points);
        List<List<LatLng>> holes = new ArrayList<>();

        if (territory.holes != null) {
            for (List<Territory.MyLatLng> savedHole : territory.holes) {
                if (savedHole == null)
                    return null;

                holes.add(myLatLngToLatLng(savedHole));
            }
        }

        return createJtsPolygon(outer, holes);
    }

    private Geometry createJtsPolygonFromMyLatLng(List<Territory.MyLatLng> points) {
        if (points == null)
            return null;

        return createJtsPolygon(myLatLngToLatLng(points), null);
    }

    // Compatibility overload for paths that have no holes.
    private Geometry createJtsPolygon(List<LatLng> path) {
        return createJtsPolygon(path, null);
    }

    // Build and validate a polygon with its exterior and interior rings.
    private Geometry createJtsPolygon(
            List<LatLng> path, List<List<LatLng>> holePaths) {

        try {
            LinearRing shell = createLinearRing(path);
            if (shell == null)
                return null;

            List<LinearRing> holeRings = new ArrayList<>();

            if (holePaths != null) {
                for (List<LatLng> holePath : holePaths) {
                    LinearRing hole = createLinearRing(holePath);
                    if (hole == null)
                        return null;

                    holeRings.add(hole);
                }
            }

            LinearRing[] holes = holeRings.toArray(new LinearRing[0]);

            org.locationtech.jts.geom.Polygon polygon = geometryFactory.createPolygon(shell, holes);

            // Repair invalid boundaries without assuming the result is one Polygon.
            Geometry repaired = polygon.buffer(0);

            if (repaired == null || repaired.isEmpty()
                    || !(repaired instanceof org.locationtech.jts.geom.Polygon)
                            && !(repaired instanceof MultiPolygon)) {
                return null;
            }

            return repaired.isValid() ? repaired : null;

        } catch (Exception e) {
            Log.e(TAG, "Could not create territory geometry", e);
            return null;
        }
    }

    // Convert a Google Maps path into a closed JTS ring with valid coordinates.
    private LinearRing createLinearRing(List<LatLng> path) {
        if (path == null || path.size() < 3)
            return null;

        List<Coordinate> coordinates = new ArrayList<>();

        for (LatLng point : path) {
            if (point == null
                    || Double.isNaN(point.latitude)
                    || Double.isNaN(point.longitude)
                    || Double.isInfinite(point.latitude)
                    || Double.isInfinite(point.longitude)
                    || point.latitude < -90 || point.latitude > 90
                    || point.longitude < -180 || point.longitude > 180) {
                return null;
            }

            Coordinate coordinate = new Coordinate(point.longitude, point.latitude);

            if (coordinates.isEmpty()
                    || coordinates.get(coordinates.size() - 1).distance(coordinate) > 1e-9) {
                coordinates.add(coordinate);
            }
        }

        // Remove a duplicate closing point before closing the ring ourselves.
        if (coordinates.size() > 1
                && coordinates.get(0).equals2D(coordinates.get(coordinates.size() - 1))) {
            coordinates.remove(coordinates.size() - 1);
        }

        if (coordinates.size() < 3)
            return null;

        coordinates.add(new Coordinate(coordinates.get(0)));

        return geometryFactory.createLinearRing(
                coordinates.toArray(new Coordinate[0]));
    }

    // Convert a JTS exterior ring to the Firebase coordinate format.
    private List<Territory.MyLatLng> jtsPolygonToMyLatLng(
            org.locationtech.jts.geom.Polygon polygon) {

        return jtsRingToMyLatLng(polygon.getExteriorRing());
    }

    // Convert all interior rings so holes can be persisted as well.
    private List<List<Territory.MyLatLng>> jtsPolygonHolesToMyLatLng(
            org.locationtech.jts.geom.Polygon polygon) {

        List<List<Territory.MyLatLng>> holes = new ArrayList<>();

        for (int i = 0; i < polygon.getNumInteriorRing(); i++) {
            holes.add(jtsRingToMyLatLng(polygon.getInteriorRingN(i)));
        }

        return holes;
    }

    private List<Territory.MyLatLng> jtsRingToMyLatLng(
            LinearRing ring) {

        List<Territory.MyLatLng> points = new ArrayList<>();
        Coordinate[] coordinates = ring.getCoordinates();

        // Do not store the repeated closing point.
        for (int i = 0; i < coordinates.length - 1; i++) {
            points.add(new Territory.MyLatLng(
                    coordinates[i].y, coordinates[i].x));
        }

        return points;
    }

    // Convert a JTS ring into Google Maps coordinates.
    private List<LatLng> jtsRingToLatLng(LinearRing ring) {
        List<LatLng> points = new ArrayList<>();

        if (ring == null || ring.isEmpty()) {
            return points;
        }

        Coordinate[] coordinates = ring.getCoordinates();

        // Ignore the final coordinate because it duplicates the first.
        for (int i = 0; i < coordinates.length - 1; i++) {
            points.add(new LatLng(
                    coordinates[i].y,
                    coordinates[i].x));
        }

        return points;
    }

    private List<LatLng> myLatLngToLatLng(List<Territory.MyLatLng> points) {
        List<LatLng> result = new ArrayList<>();

        if (points == null)
            return result;

        for (Territory.MyLatLng point : points) {
            if (point != null) {
                result.add(new LatLng(point.latitude, point.longitude));
            }
        }

        return result;
    }

    // Calculate spherical area without joining separate polygon boundaries.
    // Interior rings are subtracted from their containing polygon.
    private double calculateGeometryArea(Geometry geometry) {
        if (geometry == null || geometry.isEmpty())
            return 0;

        if (geometry instanceof org.locationtech.jts.geom.Polygon) {
            org.locationtech.jts.geom.Polygon polygon = (org.locationtech.jts.geom.Polygon) geometry;

            double area = SphericalUtil.computeArea(
                    jtsRingToLatLng(polygon.getExteriorRing()));

            for (int i = 0; i < polygon.getNumInteriorRing(); i++) {
                area -= SphericalUtil.computeArea(
                        jtsRingToLatLng(polygon.getInteriorRingN(i)));
            }

            return Math.max(0, area);
        }

        if (geometry instanceof GeometryCollection) {
            double total = 0;

            for (int i = 0; i < geometry.getNumGeometries(); i++) {
                total += calculateGeometryArea(geometry.getGeometryN(i));
            }

            return total;
        }

        return 0;
    }

    private void saveTerritoryToFirebase(List<LatLng> path, double area) {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null)
            return;

        List<Territory.MyLatLng> pts = new ArrayList<>();
        for (LatLng l : path)
            pts.add(new Territory.MyLatLng(l.latitude, l.longitude));

        mDatabase.push().setValue(new Territory(user.getUid(), user.getEmail(), pts, area, System.currentTimeMillis()));

        // Fix for Issue 1: Update the user's totalAreaClaimed stat for the leaderboard
        mUserRef.child("totalAreaClaimed").setValue(ServerValue.increment(area));
    }

    private void consumeTrackingLocation(Location location) {
        // GPS callbacks arrive on the service's background thread.
        // Move the complete operation to the main thread before touching Activity
        // state.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> consumeTrackingLocation(location));
            return;
        }

        if (!sessionRunning || location == null)
            return;

        if (location.getAccuracy() > MAX_LOCATION_ACCURACY_METERS)
            return;

        // Keep distance and path updates on the same thread as the map UI.
        if (lastAcceptedLocation != null)
            totalDistanceMeters += lastAcceptedLocation.distanceTo(location);

        lastAcceptedLocation = location;

        LatLng point = new LatLng(location.getLatitude(), location.getLongitude());
        trackedPath.add(point);

        long nowMs = SystemClock.uptimeMillis();

        // Throttle GeoJSON updates to avoid redrawing for every GPS callback.
        boolean shouldUpdatePolyline = trackedPath.size() <= 3
                || (nowMs - lastPolylineUiUpdateMs) >= TRACKING_POLYLINE_UPDATE_THROTTLE_MS;

        if (shouldUpdatePolyline) {
            refreshActivePathPolyline();
            lastPolylineUiUpdateMs = nowMs;
        }

        updateTrackingStats();

        // Follow the user only when follow mode is enabled, or before initial
        // centering.
        boolean shouldUpdateCamera = !hasCenteredOnUserLocation
                || (nowMs - lastCameraUiUpdateMs) >= TRACKING_CAMERA_UPDATE_THROTTLE_MS;

        if (((sessionRunning && followUserCamera) || !hasCenteredOnUserLocation)
                && shouldUpdateCamera) {
            moveCameraToLocation(location);
            lastCameraUiUpdateMs = nowMs;
        }
    }

    private void updateTrackingStats() {
        chipDistance.setText(String.format(Locale.US, "%.2f km", totalDistanceMeters / 1000f));
        chipArea.setText(String.format(Locale.US, "%.3f km²", SphericalUtil.computeArea(trackedPath) / 1000000.0));
        if (!sessionRunning) {
            chipSteps.setText("0");
        }
    }

    @SuppressLint("MissingPermission")
    private void centerMapOnCurrentLocation() {
        if (mapLibreMap == null) {
            return;
        }

        boolean hasFine = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarse = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (!hasFine && !hasCoarse) {
            enableMyLocation();
            return;
        }

        if (hasCenteredOnUserLocation) {
            return;
        }

        // Use high accuracy when available; approximate access is still accepted.
        int priority = hasFine
                ? Priority.PRIORITY_HIGH_ACCURACY
                : Priority.PRIORITY_BALANCED_POWER_ACCURACY;

        fusedLocationClient
                .getCurrentLocation(priority,
                        new CancellationTokenSource().getToken())
                .addOnSuccessListener(location -> {
                    if (location != null) {
                        moveCameraToLocation(location);
                    } else {
                        Toast.makeText(this, "Unable to get your current location",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .addOnFailureListener(error ->
                        Log.e(TAG, "Could not retrieve current location", error));
    }
    private void moveCameraToLocation(Location l) {
        if (mapLibreMap == null || l == null) {
            return;
        }

        mapLibreMap.animateCamera(
                org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                        new org.maplibre.android.geometry.LatLng(
                                l.getLatitude(), l.getLongitude()),
                        DEFAULT_ZOOM));

        hasCenteredOnUserLocation = true;
    }
    private boolean isPathClosed() {
        if (trackedPath.size() < 3)
            return false;
        return SphericalUtil.computeDistanceBetween(trackedPath.get(0),
                trackedPath.get(trackedPath.size() - 1)) <= CLOSE_PATH_RADIUS_METERS;
    }



    @Override
    public void onRequestPermissionsResult(int rc, @NonNull String[] p, @NonNull int[] g) {
        super.onRequestPermissionsResult(rc, p, g);

        if (rc == LOCATION_PERMISSION_REQUEST_CODE) {
            boolean hasFineLocation = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED;

            boolean hasCoarseLocation = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED;

            boolean granted = hasFineLocation || hasCoarseLocation;

            if (granted) {
                enableMyLocation();

                // Resume only if permission was requested by the Start button.
                if (pendingStartAfterPermission) {
                    pendingStartAfterPermission = false;
                    startTrackingSession();
                }
            } else {
                pendingStartAfterPermission = false;

                Toast.makeText(
                        this,
                        "Location permission is required to start tracking",
                        Toast.LENGTH_SHORT
                ).show();
            }
        }
    }}
