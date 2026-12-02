import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:root_access_example/main.dart';

void main() {
  testWidgets('shows the prompt-free root check result',
      (WidgetTester tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(const MethodChannel('root_access'),
            (MethodCall call) async {
      if (call.method == 'isRooted') {
        return <String, Object>{
          'suBinaries': <String>['/system/xbin/su'],
        };
      }
      return null;
    });

    await tester.pumpWidget(const MyApp());
    await tester.pumpAndSettle();

    expect(find.text('Rooted (no prompt): true'), findsOneWidget);
    expect(find.textContaining('/system/xbin/su'), findsOneWidget);
  });
}
