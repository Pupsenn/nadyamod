package me.vitalevich.client;
public final class ShopLayoutTest {
    private static void eq(Object expected,Object actual){if(!expected.equals(actual))throw new AssertionError(expected+" != "+actual);}
    public static void main(String[] args) {
        eq(true,ShopLayout.validRole(0));eq(true,ShopLayout.validRole(1));eq(false,ShopLayout.validRole(-1));eq(false,ShopLayout.validRole(2));
        eq(0,ShopLayout.panel(128,176,160,432).width());
        eq(148,ShopLayout.panel(182,176,160,540).width());
        eq(-1,ShopLayout.panel(0,176,160,200).x()); // fallback hidden sentinel fixed below
    }
}
