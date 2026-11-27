/// Curated 10-band AutoEQ headphone & output calibration curves
/// (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz).
class AutoEqPreset {
  final String id;
  final String name;
  final String category;
  final List<double> gains10Band;

  const AutoEqPreset({
    required this.id,
    required this.name,
    required this.category,
    required this.gains10Band,
  });
}

abstract final class AutoEqPresets {
  static const List<AutoEqPreset> all = [
    AutoEqPreset(
      id: 'flat',
      name: 'Reference Flat',
      category: 'Studio',
      gains10Band: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    ),
    AutoEqPreset(
      id: 'harman_iem',
      name: 'Harman IE 2019 Target',
      category: 'IEM',
      gains10Band: [3.2, 2.5, 0.5, -1.2, -0.5, 0.8, 2.4, 2.0, 0.5, -1.0],
    ),
    AutoEqPreset(
      id: 'sony_xm5',
      name: 'Sony WH-1000XM5',
      category: 'Bluetooth',
      gains10Band: [-2.5, -3.2, -2.0, 0.4, 1.5, 1.2, 2.2, 2.8, 1.5, 0.5],
    ),
    AutoEqPreset(
      id: 'sony_xm4',
      name: 'Sony WH-1000XM4',
      category: 'Bluetooth',
      gains10Band: [-3.0, -3.8, -2.4, 0.2, 1.8, 1.4, 2.5, 3.0, 1.8, 0.8],
    ),
    AutoEqPreset(
      id: 'airpods_pro_2',
      name: 'AirPods Pro 2',
      category: 'TWS',
      gains10Band: [1.5, 1.0, 0.0, -0.8, 0.2, 0.8, 1.6, 1.2, 0.4, -0.5],
    ),
    AutoEqPreset(
      id: 'galaxy_buds2_pro',
      name: 'Galaxy Buds2 Pro',
      category: 'TWS',
      gains10Band: [1.2, 0.8, -0.6, -1.0, 0.4, 1.0, 0.6, -1.4, -1.2, 0.4],
    ),
    AutoEqPreset(
      id: 'hd600',
      name: 'Sennheiser HD 600',
      category: 'Over-Ear',
      gains10Band: [3.8, 2.4, 0.8, -0.6, -0.4, 0.0, -0.8, 0.6, 1.2, 1.8],
    ),
    AutoEqPreset(
      id: 'blessing3',
      name: 'Moondrop Blessing 3',
      category: 'IEM',
      gains10Band: [2.8, 1.8, 0.2, -0.5, 0.0, 0.6, 0.8, -0.6, 0.4, 1.0],
    ),
    AutoEqPreset(
      id: 'car_punch',
      name: 'Car Cabin Punch',
      category: 'Car',
      gains10Band: [3.5, 2.8, 1.0, -1.5, -0.5, 0.5, 1.8, 2.5, 2.0, 1.2],
    ),
  ];

  static AutoEqPreset? byId(String? id) {
    if (id == null) return null;
    for (final preset in all) {
      if (preset.id == id) return preset;
    }
    return null;
  }
}
