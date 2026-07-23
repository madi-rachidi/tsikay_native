import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'tsikay_native_platform_interface.dart';

/// An implementation of [TsikayNativePlatform] that uses method channels.
class MethodChannelTsikayNative extends TsikayNativePlatform {
  /// The method channel used to interact with the native platform.
  @visibleForTesting
  final methodChannel = const MethodChannel('tsikay_native');

  @override
  Future<String?> getPlatformVersion() async {
    final version = await methodChannel.invokeMethod<String>('getPlatformVersion');
    return version;
  }
}
