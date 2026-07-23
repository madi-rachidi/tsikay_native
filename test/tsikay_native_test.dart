import 'package:flutter_test/flutter_test.dart';
import 'package:tsikay_native/tsikay_native.dart';
import 'package:tsikay_native/tsikay_native_platform_interface.dart';
import 'package:tsikay_native/tsikay_native_method_channel.dart';
import 'package:plugin_platform_interface/plugin_platform_interface.dart';

class MockTsikayNativePlatform
    with MockPlatformInterfaceMixin
    implements TsikayNativePlatform {

  @override
  Future<String?> getPlatformVersion() => Future.value('42');
}

void main() {
  final TsikayNativePlatform initialPlatform = TsikayNativePlatform.instance;

  test('$MethodChannelTsikayNative is the default instance', () {
    expect(initialPlatform, isInstanceOf<MethodChannelTsikayNative>());
  });

  test('getPlatformVersion', () async {
    TsikayNative tsikayNativePlugin = TsikayNative();
    MockTsikayNativePlatform fakePlatform = MockTsikayNativePlatform();
    TsikayNativePlatform.instance = fakePlatform;

    expect(await tsikayNativePlugin.getPlatformVersion(), '42');
  });
}
