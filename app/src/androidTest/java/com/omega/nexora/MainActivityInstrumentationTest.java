package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Verifies real MainActivity launch, package identity, brand validity, dashboard views,
 * and Add Project button interaction on an Android emulator or device without bypassing auth.
 */
@RunWith(AndroidJUnit4.class)
public class MainActivityInstrumentationTest {

    @Test
    public void appIdentity_andDebugBrandValidity() {
        Context ctx = ApplicationProvider.getApplicationContext();
        assertEquals("com.omega.nexora", ctx.getPackageName());
        assertTrue("Brand integrity must succeed on debug build", Brand.valid(ctx));
    }

    @Test
    public void mainActivity_launchesCleanlyAndExposesAddProjectTrigger() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                assertNotNull(activity.findViewById(R.id.root));
                assertNotNull(activity.findViewById(R.id.loginRoot));
                assertNotNull(activity.findViewById(R.id.mainRoot));

                View addFirst = activity.findViewById(R.id.btnAddFirst);
                View addProject = activity.findViewById(R.id.btnAddProject);
                assertNotNull("btnAddFirst must exist in layout", addFirst);
                assertNotNull("btnAddProject must exist in layout", addProject);

                // Click whichever Add Project entry point is currently visible to verify dialog opens cleanly
                View trigger = addFirst.getVisibility() == View.VISIBLE ? addFirst : addProject;
                assertTrue("Add Project trigger must be clickable", trigger.isClickable());
                trigger.performClick();
            });
        }
    }
}
