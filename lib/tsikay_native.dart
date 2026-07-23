
import 'tsikay_native_platform_interface.dart';

class TsikayNative {
  Future<String?> getPlatformVersion() {
    return TsikayNativePlatform.instance.getPlatformVersion();
  }
}
