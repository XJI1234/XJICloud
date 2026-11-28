import '../../../shared/domain/result.dart';
import '../../../shared/domain/domain_error.dart';
import 'selected_image.dart';
import 'dataset_manifest.dart';

Result<DatasetManifest> archiveImages(List<SelectedImage> images) {
  if (images.isEmpty || images.length > 9999) {
    return const Failure(DomainError('dataset_validation'));
  }
  const sourceTypes = {
    'jpg': {'image/jpeg', 'image/jpg'},
    'jpeg': {'image/jpeg', 'image/jpg'},
    'png': {'image/png', 'image/jpeg', 'image/jpg'},
    'webp': {'image/webp', 'image/jpeg', 'image/jpg'},
    'heic': {'image/heic', 'image/heif', 'image/jpeg', 'image/jpg'},
    'heif': {'image/heic', 'image/heif', 'image/jpeg', 'image/jpg'},
    'hif': {'image/heic', 'image/heif', 'image/jpeg', 'image/jpg'},
  };
  const sourceMime = {
    'jpg': 'image/jpeg',
    'jpeg': 'image/jpeg',
    'png': 'image/png',
    'webp': 'image/webp',
    'heic': 'image/heic',
    'heif': 'image/heif',
    'hif': 'image/heif',
  };
  const archiveExtension = {
    'image/jpeg': 'jpg',
    'image/jpg': 'jpg',
    'image/png': 'png',
    'image/webp': 'webp',
    'image/heic': 'jpg',
    'image/heif': 'jpg',
  };
  const validSnapshotExtensions = {
    'image/jpeg': {'jpg', 'jpeg'},
    'image/jpg': {'jpg', 'jpeg'},
    'image/png': {'png'},
    'image/webp': {'webp'},
    'image/heic': {'jpg'},
    'image/heif': {'jpg'},
  };
  final seen = <String>{};
  final archived = <SelectedImage, String>{};
  for (final image in images) {
    final ext = image.name.split('.').last.toLowerCase();
    final suppliedMime = image.contentType.toLowerCase();
    final mime = suppliedMime.isEmpty ? sourceMime[ext] : suppliedMime;
    if (image.name.length > 255 ||
        !image.name.contains('.') ||
        image.name.contains(RegExp(r'[/\\\x00-\x1f]')) ||
        image.sizeBytes <= 0 ||
        image.relativeName.isEmpty ||
        image.relativeName.length > 4096 ||
        !seen.add(image.sourceId) ||
        image.sourceId.isEmpty ||
        !sourceTypes.containsKey(ext) ||
        !sourceTypes[ext]!.contains(mime) ||
        image.snapshotExtension != null &&
            (!validSnapshotExtensions.containsKey(mime) ||
                !validSnapshotExtensions[mime]!.contains(
                  image.snapshotExtension!.toLowerCase(),
                ))) {
      return const Failure(DomainError('dataset_validation'));
    }
    archived[image] =
        image.snapshotExtension?.toLowerCase() ?? archiveExtension[mime] ?? ext;
  }
  final sorted = List.of(images)
    ..sort((a, b) {
      final result = a.relativeName.compareTo(b.relativeName);
      if (result != 0) return result;
      final fingerprint = a.fingerprint.compareTo(b.fingerprint);
      return fingerprint == 0 ? a.sourceId.compareTo(b.sourceId) : fingerprint;
    });
  return Success(
    DatasetManifest([
      for (var i = 0; i < sorted.length; i++)
        ArchivedImage(
          sorted[i],
          '${(i + 1).toString().padLeft(4, '0')}.${archived[sorted[i]]}',
          (const {'heic', 'heif', 'hif'}.contains(
                    sorted[i].name.split('.').last.toLowerCase(),
                  )
                  ? 'image/jpeg'
                  : sorted[i].contentType.isEmpty
                  ? sourceMime[sorted[i].name.split('.').last.toLowerCase()]!
                  : sorted[i].contentType.toLowerCase())
              .replaceFirst('image/jpg', 'image/jpeg'),
        ),
    ]),
  );
}
