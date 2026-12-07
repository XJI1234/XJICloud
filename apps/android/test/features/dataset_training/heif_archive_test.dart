import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/application/prepare_dataset.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/dataset_manifest.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/selected_image.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';

void main() {
  test('converted HEIF snapshots retain source names and archive as JPEG', () {
    for (final extension in ['heic', 'heif', 'hif']) {
      final image = SelectedImage(
        sourceId: 'source',
        name: 'photo.$extension',
        relativeName: 'photo.$extension',
        contentType: 'image/jpeg',
        snapshotExtension: 'jpg',
        sizeBytes: 42,
        fingerprint: 'converted-sha256',
      );
      final result = prepareDataset([image]);
      expect(result, isA<Success<DatasetManifest>>(), reason: extension);
      final manifest = (result as Success<DatasetManifest>).value;
      final data = jsonDecode(utf8.decode(manifest.bytes)) as Map;
      expect((data['files'] as List).single, {
        'archivedName': '0001.jpg',
        'originalName': 'photo.$extension',
        'contentType': 'image/jpeg',
        'sizeBytes': 42,
      });
      expect(manifest.files.single.source.fingerprint, 'converted-sha256');
    }
  });
}
