package me.vitalevich.client;
public final class VisualStateTest {
    private static void eq(Object expected,Object actual){if(!expected.equals(actual))throw new AssertionError(expected+" != "+actual);}
    public static void main(String[] args) {
        eq(0,VisualState.secondsLeft(40,20,60));
        eq(2,VisualState.secondsLeft(40,20,21));
        eq(1,VisualState.secondsLeft(20,20,20));
        eq(0,VisualState.secondsLeft(0,20,20));
        eq(2,VisualState.secondsLeft(40,20,18));
        eq(true,VisualState.validPose(0));eq(true,VisualState.validPose(2));eq(false,VisualState.validPose(3));eq(false,VisualState.validPose(-1));
        eq(java.util.List.of(0,17,34,51),VisualState.cells(0,51,true));
        eq(java.util.List.of(51),VisualState.cells(0,51,false));
        eq(java.util.List.of(240),VisualState.cells(-1,240,false));
        eq(java.util.List.of(),VisualState.cells(0,256,true));
        // A fresh click starts only at the selected cell (never the previous drag).
        eq(java.util.List.of(51),VisualState.cells(-1,51,true));
    }
}
