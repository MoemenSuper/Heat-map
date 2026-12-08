package com.example.heat_map_java_test_ux;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;

import com.google.android.gms.maps.model.LatLng;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.maps.android.SphericalUtil;
import com.skydoves.colorpickerview.ColorEnvelope;
import com.skydoves.colorpickerview.ColorPickerDialog;
import com.skydoves.colorpickerview.listeners.ColorEnvelopeListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ProfileActivity extends AppCompatActivity {

    private static final String TAG = "ProfileActivity";
    private TextView usernameText, areaStat, distanceStat;
    private FirebaseAuth mAuth;
    private DatabaseReference mUserRef;
    private DatabaseReference mTerritoryRef;
    private String profileUserId;
    private ValueEventListener userProfileListener;
    private ValueEventListener territoryStatsListener;

    private MaterialCardView cardNovice, cardExplorer, cardMaster;
    private android.widget.ImageView iconNovice, iconExplorer, iconMaster;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        mAuth = FirebaseAuth.getInstance();

        String userId = getIntent().getStringExtra("USER_ID");
        boolean isOtherProfile = userId != null;

        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            finish();
            return;
        }

        if (!isOtherProfile) {
            userId = currentUser.getUid();
        }

        // Retain the target ID so Firebase listeners can be reattached in onStart().
        profileUserId = userId;

        String dbUrl = "https://heatmap-48e81-default-rtdb.europe-west1.firebasedatabase.app/";
        mUserRef = FirebaseDatabase.getInstance(dbUrl).getReference("users").child(userId);
        mTerritoryRef = FirebaseDatabase.getInstance(dbUrl).getReference("territories");

        usernameText = findViewById(R.id.username_text);
        areaStat = findViewById(R.id.stat_area_value);
        distanceStat = findViewById(R.id.stat_distance_value);

        cardNovice = findViewById(R.id.award_novice_card);
        cardExplorer = findViewById(R.id.award_explorer_card);
        cardMaster = findViewById(R.id.award_master_card);

        iconNovice = findViewById(R.id.award_novice_icon);
        iconExplorer = findViewById(R.id.award_explorer_icon);
        iconMaster = findViewById(R.id.award_master_icon);

        Toolbar toolbar = findViewById(R.id.toolbar);
        TextView toolbarTitle = findViewById(R.id.toolbar_title);
        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> finish());
            if (isOtherProfile && toolbarTitle != null) {
                toolbarTitle.setText("Member Profile");
            }
        }

        View usernameContainer = findViewById(R.id.username_container);
        if (isOtherProfile) {
            usernameContainer.setOnClickListener(null);
            findViewById(R.id.edit_username_hint).setVisibility(View.GONE);
            findViewById(R.id.color_label).setVisibility(View.GONE);
            findViewById(R.id.color_custom).setVisibility(View.GONE);
            findViewById(R.id.logout_button).setVisibility(View.GONE);
        } else {
            usernameContainer.setOnClickListener(v -> showEditUsernameDialog());
            findViewById(R.id.logout_button).setOnClickListener(v -> {
                mAuth.signOut();
                Intent intent = new Intent(ProfileActivity.this, MainActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
            });
            setupColorPickers();
        }

    }

    // Attach listeners only while the Profile screen is visible.
    @Override
    protected void onStart() {
        super.onStart();

        if (mUserRef != null) {
            loadUserProfile();
        }

        if (mTerritoryRef != null && profileUserId != null) {
            calculateStatsFromExistingData(profileUserId);
        }
    }

    private void setupColorPickers() {
        findViewById(R.id.color_custom).setOnClickListener(v -> {
            new ColorPickerDialog.Builder(this)
                    .setTitle("Pick Color")
                    .setPreferenceName("MyColorPicker")
                    .setPositiveButton("Choose", new ColorEnvelopeListener() {
                        @Override
                        public void onColorSelected(ColorEnvelope envelope, boolean fromUser) {
                            String hexColor = "#" + envelope.getHexCode();
                            updateTerritoryColor(hexColor);
                        }
                    })
                    .setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss())
                    .attachAlphaSlideBar(false)
                    .attachBrightnessSlideBar(true)
                    .show();
        });
    }

    private void updateTerritoryColor(String hexColor) {
        if (mUserRef == null) return;

        // Update the preview only after Firebase confirms the write.
        mUserRef.child("territoryColor").setValue(hexColor)
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(this, "Territory color updated!", Toast.LENGTH_SHORT).show();
                    updateColorSelectionUI(hexColor);
                })
                .addOnFailureListener(error -> {
                    Log.e(TAG, "Could not update territory color", error);
                    Toast.makeText(this, "Could not update territory color.",
                            Toast.LENGTH_LONG).show();
                });
    }

    private void updateColorSelectionUI(String selectedColor) {
        if (getIntent().getStringExtra("USER_ID") != null) return;

        View previewBox = findViewById(R.id.color_preview_box);
        if (previewBox != null && selectedColor != null) {
            try {
                previewBox.setBackgroundColor(Color.parseColor(selectedColor));
            } catch (Exception e) {
                Log.e(TAG, "Error parsing color: " + selectedColor);
            }
        }
    }

    private void showEditUsernameDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Edit Username");

        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(usernameText.getText().toString());
        input.setTextColor(ContextCompat.getColor(this, R.color.white));
        builder.setView(input);

        builder.setPositiveButton("Save", (dialog, which) -> {
            String newUsername = input.getText().toString().trim();

            if (newUsername.isEmpty()) {
                Toast.makeText(this, "Username cannot be empty.",
                        Toast.LENGTH_SHORT).show();
                return;
            }

            if (mUserRef == null) return;

            // Confirm the change through Firebase before showing success.
            mUserRef.child("username").setValue(newUsername)
                    .addOnSuccessListener(aVoid ->
                            Toast.makeText(this, "Username updated!",
                                    Toast.LENGTH_SHORT).show())
                    .addOnFailureListener(error -> {
                        Log.e(TAG, "Could not update username", error);
                        Toast.makeText(this, "Could not update username.",
                                Toast.LENGTH_LONG).show();
                    });
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());

        builder.show();
    }

    private void loadUserProfile() {
        if (userProfileListener != null) {
            mUserRef.removeEventListener(userProfileListener);
        }

        userProfileListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                User user = snapshot.getValue(User.class);
                if (user != null) {
                    usernameText.setText(user.username);
                    if (user.territoryColor != null) {
                        updateColorSelectionUI(user.territoryColor);
                    }
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Profile listener cancelled: " + error.getMessage());
                Toast.makeText(ProfileActivity.this, "Could not load profile.",
                        Toast.LENGTH_LONG).show();
            }

        };

        mUserRef.addValueEventListener(userProfileListener);
    }

    private void calculateStatsFromExistingData(String userId) {
        if (territoryStatsListener != null) {
            mTerritoryRef.removeEventListener(territoryStatsListener);
        }

        TextView stepsStat = findViewById(R.id.stat_steps_value);

        territoryStatsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                double totalAreaM2 = 0;
                double totalDistanceMeters = 0;

                for (DataSnapshot territorySnapshot : snapshot.getChildren()) {
                    Territory t = territorySnapshot.getValue(Territory.class);
                    if (t != null && userId.equals(t.userId)) {
                        totalAreaM2 += t.area;
                        if (t.points != null && t.points.size() > 1) {
                            List<LatLng> path = new ArrayList<>();
                            for (Territory.MyLatLng p : t.points) path.add(new LatLng(p.latitude, p.longitude));
                            totalDistanceMeters += SphericalUtil.computeLength(path);
                        }
                    }
                }

                double areaKm2 = totalAreaM2 / 1_000_000.0;
                double distKm = totalDistanceMeters / 1000.0;

                // Always display in km² to save space and for better readability as the territory grows
                // Use m² for smaller territories and km² from exactly 1 km².
                if (totalAreaM2 >= 1_000_000.0) {
                    areaStat.setText(String.format(Locale.US, "%.2f km²", areaKm2));
                } else {
                    areaStat.setText(String.format(Locale.US, "%,.0f m²", totalAreaM2));
                }

                distanceStat.setText(String.format(Locale.US, "%.1f km", distKm));

                // Load steps from user profile instead of territories
                mUserRef.child("totalSteps").get().addOnSuccessListener(userSnapshot -> {
                    long steps = 0;
                    if (userSnapshot.exists()) {
                        Object val = userSnapshot.getValue();
                        if (val instanceof Long) steps = (Long) val;
                        else if (val instanceof Double) steps = ((Double) val).longValue();
                    }
                    if (stepsStat != null) stepsStat.setText(String.valueOf(steps));
                });

                updateAwards(areaKm2, distKm);
            }
            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Territory statistics listener cancelled: "
                        + error.getMessage());
                Toast.makeText(ProfileActivity.this, "Could not load territory statistics.",
                        Toast.LENGTH_LONG).show();
            }
        };

        mTerritoryRef.addValueEventListener(territoryStatsListener);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mUserRef != null && userProfileListener != null) {
            mUserRef.removeEventListener(userProfileListener);
            userProfileListener = null;
        }
        if (mTerritoryRef != null && territoryStatsListener != null) {
            mTerritoryRef.removeEventListener(territoryStatsListener);
            territoryStatsListener = null;
        }
    }

    private void updateAwards(double areaKm2, double distKm) {
        // Recalculate every award on each statistics update.
        setAwardState(cardNovice, iconNovice, distKm >= 0.5);
        setAwardState(cardExplorer, iconExplorer, areaKm2 >= 0.005);
        setAwardState(cardMaster, iconMaster, distKm >= 5.0);
    }

    private void setAwardState(
            MaterialCardView card,
            android.widget.ImageView icon,
            boolean unlocked) {

        if (card == null || icon == null) return;

        // Keep the existing dark card background for both states.
        card.setCardBackgroundColor(
                android.graphics.Color.parseColor("#1E1E1E"));

        if (unlocked) {
            int green = android.graphics.Color.parseColor("#4CAF50");
            card.setStrokeColor(green);
            icon.setColorFilter(green);
        } else {
            // Restore the original subtle locked appearance from the XML.
            int lockedBorder = android.graphics.Color.parseColor("#1AFFFFFF");
            int grey = android.graphics.Color.parseColor("#8E8E93");
            card.setStrokeColor(lockedBorder);
            icon.setColorFilter(grey);
        }
    }
}
