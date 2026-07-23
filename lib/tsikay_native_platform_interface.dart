import 'package:plugin_platform_interface/plugin_platform_interface.dart';

import 'tsikay_native_method_channel.dart';

abstract class TsikayNativePlatform extends PlatformInterface {
  /// Constructs a TsikayNativePlatform.
  TsikayNativePlatform() : super(token: _token);

  static final Object _token = Object();

  static TsikayNativePlatform _instance = MethodChannelTsikayNative();

  /// The default instance of [TsikayNativePlatform] to use.
  ///
  /// Defaults to [MethodChannelTsikayNative].
  static TsikayNativePlatform get instance => _instance;

  /// Platform-specific implementations should set this with their own
  /// platform-specific class that extends [TsikayNativePlatform] when
  /// they register themselves.
  static set instance(TsikayNativePlatform instance) {
    PlatformInterface.verifyToken(instance, _token);
    _instance = instance;
  }

  Future<String?> getPlatformVersion() {
    throw UnimplementedError('platformVersion() has not been implemented.');
  }
}
