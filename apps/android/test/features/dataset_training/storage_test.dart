import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/oss_upload_adapter.dart';
import 'package:xjicloud_mobile/features/dataset_training/application/prepare_dataset.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/dataset_manifest.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/selected_image.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/local_upload_checkpoint.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/upload_checkpoint_port.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';
import 'package:xjicloud_mobile/shared/domain/cancellation.dart';

import 'submit_dataset_test.dart' show manifest;

class Transport implements HttpClientAdapter {
  RequestOptions? sent;
  int status = 200;
  int count = 0;
  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    sent = options;
    count++;
    if (requestStream != null) await requestStream.drain<void>();
    return ResponseBody.fromString('', status);
  }

  @override
  void close({bool force = false}) {}
}

void main() {
  test('OSS has no Bearer, forbids redirects and maps signature expiry without retry', () async {
    final transport = Transport();
    final oss = OssUploadAdapter(dio: Dio()..httpClientAdapter = transport);
    addTearDown(oss.close);
    expect(
      await oss.put(
        'https://oss.test/image?Signature=example',
        'image/jpeg',
        1,
        Stream.value([1]),
        Cancellation(),
        (_) {},
      ),
      isA<Success<void>>(),
    );
    expect(
      transport.sent!.headers.keys.map((k) => k.toLowerCase()),
      isNot(contains('authorization')),
    );
    expect(transport.sent!.followRedirects, isFalse);
    transport.status = 403;
    final expired = await oss.put(
      'https://oss.test/image',
      'image/jpeg',
      1,
      Stream.value([1]),
      Cancellation(),
      (_) {},
    );
    expect((expired as Failure<void>).error.code, 'signature_expired');
    transport.status = 302;
    expect(
      (await oss.put(
        'https://oss.test/image',
        'image/jpeg',
        1,
        Stream.value([1]),
        Cancellation(),
        (_) {},
      ) as Failure<void>).error.code,
      'redirect',
    );
    expect(transport.count, 3);
    expect(
      await oss.put(
        'http://oss.test/image',
        'image/jpeg',
        1,
        Stream.value([1]),
        Cancellation(),
        (_) {},
      ),
      isA<Failure<void>>(),
    );
    expect(transport.count, 3);
  });
  test(
    'converted HEIF archive identity survives checkpoint roundtrip',
    () async {
      final root = await Directory.systemTemp.createTemp(
        'xji-heif-checkpoint-',
      );
      addTearDown(() => root.delete(recursive: true));
      final converted = SelectedImage(
        sourceId: 'heif-source',
        name: 'photo.heif',
        relativeName: 'photo.heif',
        contentType: 'image/jpeg',
        snapshotExtension: 'jpg',
        sizeBytes: 42,
        fingerprint: 'converted-sha256',
      );
      final archive = prepareDataset([converted]);
      expect(archive, isA<Success<DatasetManifest>>());
      final manifest = (archive as Success<DatasetManifest>).value;
      final store = LocalUploadCheckpoint(() => Future.value(root.path));
      expect(
        await store.write(
          DatasetCheckpoint(
            userId: 'u',
            projectId: 'p',
            name: 'scan',
            manifest: manifest,
          ),
        ),
        isA<Success<void>>(),
      );
      final loaded = (await LocalUploadCheckpoint(
        () => Future.value(root.path),
      ).read('u') as Success<DatasetCheckpoint?>).value!;
      expect(loaded.manifest.files.single.archivedName, '0001.jpg');
      expect(loaded.manifest.files.single.contentType, 'image/jpeg');
      expect(loaded.manifest.files.single.source.name, 'photo.heif');
      expect(
        loaded.manifest.files.single.source.fingerprint,
        'converted-sha256',
      );
    },
  );
  test('checkpoint roundtrips private identities and confirmed objects; no signed URLs', () async {
    final root = await Directory.systemTemp.createTemp('xji-dataset-journal-');
    addTearDown(() => root.delete(recursive: true));
    final store = LocalUploadCheckpoint(() => Future.value(root.path));
    final state = DatasetCheckpoint(
      userId: 'u',
      projectId: 'p',
      name: 'scan',
      manifest: manifest(),
      jobId: 'j',
      phase: DatasetUploadPhase.uploading,
      confirmed: {'0001.jpg'},
    );
    expect(await store.write(state), isA<Success<void>>());
    final cold = LocalUploadCheckpoint(() => Future.value(root.path));
    final loaded = (await cold.read('u') as Success<DatasetCheckpoint?>).value!;
    expect(loaded.confirmed, {'0001.jpg'});
    expect(loaded.manifest.files.first.archivedName, '0001.jpg');
    expect(loaded.manifest.files.first.source.fingerprint, 'hash1');
    expect(
      (await cold.read('other') as Success<DatasetCheckpoint?>).value,
      isNull,
    );
    final contents = await Stream.fromIterable(
      await root.list().where((e) => e is File).cast<File>().toList(),
    ).asyncMap((f) => f.readAsString()).join();
    expect(contents, isNot(contains('https://')));
    expect(contents, isNot(contains('Signature')));
    expect(await cold.remove('u'), isA<Success<void>>());
    expect(
      (await store.read('u') as Success<DatasetCheckpoint?>).value,
      isNull,
    );
  });
  test(
    'legacy checkpoints keep their confirmed archive names and formats',
    () async {
      final root = await Directory.systemTemp.createTemp('xji-dataset-legacy-');
      addTearDown(() => root.delete(recursive: true));
      final user = base64Url.encode(utf8.encode('u'));
      final base = '${root.path}/$user';
      await File('$base.sources.json').writeAsString(
        jsonEncode([
          {
            'sourceId': '1',
            'name': 'photo.jpeg',
            'relativeName': 'photo.jpeg',
            'contentType': 'image/jpeg',
            'sizeBytes': 3,
            'fingerprint': 'hash1',
          },
          {
            'sourceId': '2',
            'name': 'photo.png',
            'relativeName': 'photo.png',
            'contentType': '',
            'sizeBytes': 4,
            'fingerprint': 'hash2',
          },
          {
            'sourceId': '3',
            'name': 'photo.webp',
            'relativeName': 'photo.webp',
            'contentType': 'image/webp',
            'sizeBytes': 5,
            'fingerprint': 'hash3',
          },
        ]),
      );
      await File('$base.state.json').writeAsString(
        jsonEncode({
          'userId': 'u',
          'projectId': 'p',
          'name': 'scan',
          'jobId': 'j',
          'phase': 'uploading',
          'confirmed': ['0001.jpeg', '0002.png', '0003.webp'],
        }),
      );

      final loaded = (await LocalUploadCheckpoint(
        () => Future.value(root.path),
      ).read('u') as Success<DatasetCheckpoint?>).value!;
      expect(loaded.manifest.files.map((f) => f.archivedName), [
        '0001.jpeg',
        '0002.png',
        '0003.webp',
      ]);
      expect(loaded.manifest.files.map((f) => f.contentType), [
        'image/jpeg',
        'image/png',
        'image/webp',
      ]);
      expect(loaded.confirmed, {'0001.jpeg', '0002.png', '0003.webp'});
    },
  );
}
