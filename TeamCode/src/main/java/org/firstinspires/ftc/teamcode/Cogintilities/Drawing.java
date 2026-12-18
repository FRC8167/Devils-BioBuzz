package org.firstinspires.ftc.teamcode.Cogintilities;

import com.bylazar.field.FieldImages;
import com.bylazar.field.FieldManager;
import com.bylazar.field.ImagePreset;
import com.bylazar.field.PanelsField;
import com.bylazar.field.Style;

public class Drawing {
    private static final FieldManager panelsField = PanelsField.INSTANCE.getField();
//    private static final int image = panelsField.registerImage("./example.png");

    // Reusable style for robot footprint
    private static final Style robotStyle = new Style("", "blue", 1.0);

    public static void init() {
        // Choose the coordinate system that matches your library
//        panelsField.setOffsets(PanelsField.INSTANCE.getPresets().getDEFAULT_FTC());
        // panelsField.setOffsets(PanelsField.INSTANCE.getPresets().getROAD_RUNNER());
         panelsField.setBackground(FieldImages.INSTANCE.getBIOBUZZ().getDARK());
         panelsField.setOffsets(PanelsField.INSTANCE.getPresets().getPEDRO_PATHING());
    }

    /**
     * Draws a robot pose (x, y) and heading on the Panels Field view.
     */
    public static void drawRobot(double x, double y, double headingRad, double radius) {

        panelsField.setStyle(robotStyle);

        // Move cursor to robot position and rotate to match heading
        panelsField.moveCursor(x, y);
//        panelsField.setCursorHeading(headingRad); // Use setCursorHeadingDegrees(...) if passing degrees

        // Draw circular chassis and forward heading indicator line
        panelsField.circle(radius);
        panelsField.line(x + Math.cos(headingRad)*radius, y + Math.sin(headingRad)*radius);

        // Push frame to dashboard
        panelsField.update();
    }

    public static void drawExampleShapes() {
        panelsField.setStyle("red", "blue", 2.0);
        panelsField.setStyle(new Style("red", "blue", 2.0));

        panelsField.moveCursor(0.0, 0.0);
        panelsField.setCursorHeading(Math.PI/4);

        panelsField.circle(2.0);
        panelsField.line(10.0, 0.0);
        panelsField.rect(10.0, 5.0);
//        panelsField.img(10.0, 10.0, image);

        panelsField.update();
    }
}
