package dev.arjunkadam.stocksense.seed;

import dev.arjunkadam.stocksense.catalog.Unit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * The catalogue of a fictional sheet-metal and structural fabrication shop in Kanpur. Steel prices
 * come from section weights (kg per sheet or per 6 m length) times a per-kg rate, so the numbers
 * are in a realistic range; every company and person named here is made up.
 */
final class DemoCatalog {

  private DemoCatalog() {}

  record Item(String sku, String name, String category, int supplier, Unit unit, BigDecimal cost, BigDecimal price,
      BigDecimal reorder, String home, String description) {}

  static final List<String> CATEGORIES = List.of("MS Sheets & Plates", "Angles & Channels", "Flats & Bars",
      "Pipes & Tubes", "Fasteners", "Welding Consumables", "Abrasives", "Paints & Primers", "Hardware & Safety");

  record SupplierSpec(String name, String contact, String email, String city) {}

  static final List<SupplierSpec> SUPPLIERS = List.of(
      new SupplierSpec("Ganga Steel Traders", "Rakesh Agarwal", "sales@gangasteel.example", "Kanpur"),
      new SupplierSpec("Awadh Tubes & Pipes", "Farhan Siddiqui", "orders@awadhtubes.example", "Lucknow"),
      new SupplierSpec("Mehta Fasteners", "Kunal Mehta", "kunal@mehtafasteners.example", "Kanpur"),
      new SupplierSpec("Shree Weld Supplies", "Deepak Tiwari", "shreeweld@supplies.example", "Kanpur"),
      new SupplierSpec("Lakshmi Paints & Hardware", "Sunita Mishra", "lakshmi.hardware@shop.example", "Lucknow"));

  record WarehouseSpec(String code, String name, String city) {}

  static final List<WarehouseSpec> WAREHOUSES = List.of(
      new WarehouseSpec("MAIN", "Main store, Dada Nagar", "Kanpur"),
      new WarehouseSpec("YARD", "Raw material yard, Panki", "Kanpur"),
      new WarehouseSpec("LKO", "Site store, Chinhat", "Lucknow"));

  static final List<String> CUSTOMERS = List.of("Verma Gate & Grill Works", "Sharma Engineering Co.",
      "Om Sai Constructions", "Kanpur Agro Equipments", "Singh Roofing Solutions", "Lucknow Shed Builders",
      "Bharat Trolley Works", "Neelkanth Fabricators", "Patel Industrial Racks", "Sai Steel Furniture",
      "Gomti Interiors", "Unnao Cold Storage Projects");

  private static final double STEEL = 7.85;
  private static final double MS_RATE = 62;
  private static final double PIPE_RATE = 72;
  private static final double GI_RATE = 80;

  static List<Item> items() {
    List<Item> items = new ArrayList<>();
    for (double t : new double[] {0.8, 1.0, 1.2, 1.6, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0}) {
      double kg = 1.25 * 2.5 * t * STEEL;
      int reorder = t <= 2.0 ? 30 : t <= 4 ? 20 : 10;
      items.add(steel("MS-SH-" + fmt(t), "MS sheet " + fmt(t) + " mm, 1250 x 2500", 0, 0, Unit.SHEET, kg * MS_RATE,
          reorder, "Hot/cold rolled mild steel sheet, IS 2062, about " + Math.round(kg) + " kg per sheet."));
    }
    for (int t : new int[] {3, 4, 5}) {
      double kg = 1.25 * 2.5 * (t + 0.6) * STEEL;
      items.add(steel("MS-CHQ-" + t, "MS chequered plate " + t + " mm, 1250 x 2500", 0, 0, Unit.SHEET, kg * MS_RATE,
          8, "Anti-skid chequered plate for stairs and platforms, about " + Math.round(kg) + " kg per sheet."));
    }
    for (double t : new double[] {0.5, 0.63, 0.8}) {
      double kg = 1.22 * 2.44 * t * STEEL;
      items.add(steel("GI-SH-" + fmt(t), "GI plain sheet " + fmt(t) + " mm, 1220 x 2440", 0, 0, Unit.SHEET,
          kg * GI_RATE, 25, "Galvanised sheet for ducting and enclosures, about " + Math.round(kg) + " kg."));
    }
    int[][] angles = {{25, 3}, {32, 3}, {35, 5}, {40, 5}, {50, 5}, {50, 6}, {65, 6}, {75, 6}};
    for (int[] a : angles) {
      double kgm = (2.0 * a[0] - a[1]) * a[1] * STEEL / 1000;
      String size = a[0] + "x" + a[0] + "x" + a[1];
      items.add(steel("MS-ANG-" + size, "MS angle " + size + " mm, 6 m", 1, 0, Unit.LENGTH, 6 * kgm * MS_RATE,
          a[0] <= 50 ? 40 : 20, "Equal angle, about " + fmt1(6 * kgm) + " kg per 6 m length."));
    }
    double[][] channels = {{75, 7.14}, {100, 9.56}, {125, 13.1}, {150, 16.8}};
    for (double[] c : channels) {
      int h = (int) c[0];
      items.add(steel("ISMC-" + h, "ISMC " + h + " channel, 6 m", 1, 0, Unit.LENGTH, 6 * c[1] * MS_RATE,
          h <= 100 ? 15 : 8, "Indian standard medium channel, " + c[1] + " kg/m."));
    }
    int[][] flats = {{25, 5}, {32, 6}, {40, 6}, {50, 6}, {50, 10}};
    for (int[] f : flats) {
      double kgm = f[0] * f[1] * STEEL / 1000;
      String size = f[0] + "x" + f[1];
      items.add(steel("MS-FLT-" + size, "MS flat " + size + " mm, 6 m", 2, 0, Unit.LENGTH, 6 * kgm * MS_RATE, 30,
          "Mild steel flat bar, about " + fmt1(6 * kgm) + " kg per length."));
    }
    for (int d : new int[] {8, 10, 12, 16, 20}) {
      double kgm = d * d / 162.0;
      items.add(steel("MS-RND-" + d, "MS round bar " + d + " mm, 6 m", 2, 0, Unit.LENGTH, 6 * kgm * MS_RATE,
          d <= 12 ? 40 : 15, "Bright/black round bar, " + fmt1(kgm) + " kg/m."));
    }
    int[][] tubes = {{25, 25, 2}, {40, 40, 2}, {50, 50, 3}, {40, 20, 2}, {60, 40, 2}};
    for (int[] t : tubes) {
      double kgm = 2.0 * (t[0] + t[1] - 2 * t[2]) * t[2] * STEEL / 1000;
      boolean square = t[0] == t[1];
      String size = t[0] + "x" + t[1] + "x" + t[2];
      items.add(steel((square ? "MS-SQT-" : "MS-RCT-") + size, (square ? "MS square tube " : "MS rectangular tube ")
          + size + " mm, 6 m", 3, 1, Unit.LENGTH, 6 * kgm * PIPE_RATE, 30, "Hollow section for gates, frames and "
          + "furniture, about " + fmt1(6 * kgm) + " kg per length."));
    }
    double[][] pipes = {{15, 1.44}, {20, 1.87}, {25, 2.93}, {32, 3.79}, {40, 4.37}, {50, 6.19}};
    for (double[] p : pipes) {
      int nb = (int) p[0];
      items.add(steel("ERW-" + nb + "NB", "ERW pipe " + nb + " NB medium, 6 m", 3, 1, Unit.LENGTH,
          6 * p[1] * PIPE_RATE, nb <= 25 ? 30 : 15, "IS 1239 medium class black pipe, " + p[1] + " kg/m."));
    }
    for (double[] p : new double[][] {{15, 1.44}, {25, 2.93}}) {
      int nb = (int) p[0];
      items.add(steel("GI-PIPE-" + nb + "NB", "GI pipe " + nb + " NB medium, 6 m", 3, 1, Unit.LENGTH,
          6 * p[1] * 85, 20, "Galvanised pipe for railings and water lines, " + p[1] + " kg/m."));
    }

    Object[][] bought = {
        {"BLT-M8x25", "Hex bolt M8 x 25, box of 100", 4, 2, Unit.BOX, 240, 15, "Grade 8.8, zinc plated."},
        {"BLT-M10x40", "Hex bolt M10 x 40, box of 100", 4, 2, Unit.BOX, 520, 15, "Grade 8.8, zinc plated."},
        {"BLT-M12x50", "Hex bolt M12 x 50, box of 100", 4, 2, Unit.BOX, 950, 10, "Grade 8.8, zinc plated."},
        {"BLT-M16x75", "Hex bolt M16 x 75, box of 50", 4, 2, Unit.BOX, 1300, 6, "Grade 8.8, black."},
        {"NUT-M8", "Hex nut M8, box of 100", 4, 2, Unit.BOX, 90, 15, "Zinc plated."},
        {"NUT-M10", "Hex nut M10, box of 100", 4, 2, Unit.BOX, 150, 15, "Zinc plated."},
        {"NUT-M12", "Hex nut M12, box of 100", 4, 2, Unit.BOX, 230, 10, "Zinc plated."},
        {"NUT-M16", "Hex nut M16, box of 50", 4, 2, Unit.BOX, 260, 6, "Black."},
        {"WSH-M10", "Plain washer M10, box of 100", 4, 2, Unit.BOX, 60, 10, "Zinc plated."},
        {"WSH-M12", "Plain washer M12, box of 100", 4, 2, Unit.BOX, 85, 10, "Zinc plated."},
        {"ANC-10x75", "Anchor fastener 10 x 75, box of 50", 4, 2, Unit.BOX, 1100, 5, "Sleeve anchor for concrete."},
        {"SDS-12x25", "Self-drilling screw 12-14 x 25, box of 100", 4, 2, Unit.BOX, 320, 12,
            "Hex head with EPDM washer, for roofing sheets."},
        {"ELE-6013-2.5", "Welding electrode E6013 2.5 mm", 5, 3, Unit.KG, 185, 40,
            "General purpose rutile electrode, 2 kg packets."},
        {"ELE-6013-3.15", "Welding electrode E6013 3.15 mm", 5, 3, Unit.KG, 175, 60,
            "General purpose rutile electrode, 5 kg packets."},
        {"ELE-6013-4.0", "Welding electrode E6013 4.0 mm", 5, 3, Unit.KG, 170, 30,
            "General purpose rutile electrode, 5 kg packets."},
        {"MIG-0.8", "MIG wire ER70S-6 0.8 mm", 5, 3, Unit.KG, 140, 45, "Copper coated, 15 kg spools."},
        {"MIG-1.2", "MIG wire ER70S-6 1.2 mm", 5, 3, Unit.KG, 130, 30, "Copper coated, 15 kg spools."},
        {"CUT-355", "Cut-off wheel 355 mm (14 in)", 6, 3, Unit.PCS, 210, 25, "For chop saws."},
        {"CUT-100", "Cutting disc 100 mm (4 in)", 6, 3, Unit.PCS, 22, 150, "Thin 1 mm disc for angle grinders."},
        {"GRD-100", "Grinding disc 100 mm (4 in)", 6, 3, Unit.PCS, 38, 80, "6 mm depressed-centre wheel."},
        {"FLP-100-60", "Flap disc 100 mm, 60 grit", 6, 3, Unit.PCS, 55, 60, "Zirconia, for weld finishing."},
        {"PNT-RO", "Red oxide primer", 7, 4, Unit.LITRE, 210, 30, "Anti-corrosive primer for mild steel."},
        {"PNT-ZC", "Zinc chromate primer", 7, 4, Unit.LITRE, 260, 15, "Primer for GI and aluminium."},
        {"PNT-ENM-BLK", "Synthetic enamel, black", 7, 4, Unit.LITRE, 330, 20, "Gloss finish coat."},
        {"PNT-THN", "Paint thinner", 7, 4, Unit.LITRE, 140, 25, "For enamel and primer."},
        {"HW-HNG-100", "Weld-on hinge 100 mm", 8, 4, Unit.PCS, 28, 60, "Bullet hinge for gates."},
        {"HW-TBT-200", "Tower bolt 200 mm", 8, 4, Unit.PCS, 65, 30, "MS tower bolt, zinc plated."},
        {"SAF-GLV", "Leather welding gloves", 8, 4, Unit.SET, 180, 12, "One pair, split leather."},
        {"SAF-GOG", "Safety goggles", 8, 4, Unit.PCS, 75, 10, "Clear polycarbonate, anti-fog."},
        {"SAF-HLM", "Auto-darkening welding helmet", 8, 4, Unit.PCS, 1450, 3, "Shade 9-13."},
    };
    for (Object[] b : bought) {
      BigDecimal cost = BigDecimal.valueOf(((Number) b[5]).doubleValue()).setScale(2, RoundingMode.HALF_UP);
      items.add(new Item((String) b[0], (String) b[1], CATEGORIES.get((int) b[2]), (int) b[3], (Unit) b[4], cost,
          cost.multiply(BigDecimal.valueOf(1.25)).setScale(0, RoundingMode.HALF_UP).setScale(2),
          BigDecimal.valueOf(((Number) b[6]).longValue()), "MAIN", (String) b[7]));
    }
    return items;
  }

  private static Item steel(String sku, String name, int category, int supplier, Unit unit, double cost, int reorder,
      String description) {
    BigDecimal c = BigDecimal.valueOf(cost).setScale(0, RoundingMode.HALF_UP).setScale(2);
    BigDecimal price = c.multiply(BigDecimal.valueOf(1.12)).setScale(0, RoundingMode.HALF_UP).setScale(2);
    return new Item(sku, name, CATEGORIES.get(category), supplier, unit, c, price, BigDecimal.valueOf(reorder), "YARD",
        description);
  }

  private static String fmt(double t) {
    return BigDecimal.valueOf(t).stripTrailingZeros().toPlainString();
  }

  private static String fmt1(double t) {
    return BigDecimal.valueOf(t).setScale(1, RoundingMode.HALF_UP).toPlainString();
  }
}
