# HardcoreResetCycle

[English](README.md) | 日本語

[![Build and tests](https://img.shields.io/github/actions/workflow/status/jukey17/HardcoreResetCycle/release.yml?branch=main&label=build%20%26%20tests)](https://github.com/jukey17/HardcoreResetCycle/actions/workflows/release.yml?query=branch%3Amain)
[![Release](https://img.shields.io/github/v/release/jukey17/HardcoreResetCycle?label=release)](https://github.com/jukey17/HardcoreResetCycle/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/jukey17/HardcoreResetCycle/total)](https://github.com/jukey17/HardcoreResetCycle/releases)
[![Paper 26.1.2+](https://img.shields.io/badge/Paper-26.1.2%2B-blue)](https://papermc.io/downloads/paper)
[![Java 25](https://img.shields.io/badge/Java-25-orange)](https://adoptium.net/temurin/releases/?version=25)
[![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE)

ハードコアのサーバーを、死亡のたびに新しいワールドで遊び直せるようにする [Paper](https://papermc.io/) のプラグインです。

1. 参加者が死ぬと、理由と死亡者を告知し、カウントダウンのあとに全員を切断してサーバーを止めます。
2. 次の起動で、サーバーがワールドを開く前に、終わったワールドを `hardcore-archives/` へ移します。
3. 新しいワールドで次の回が始まります。

全滅ルールのあいだは、死んだ人は生き残っている人を観戦できます。

## 必要なもの

- Paper 26.1.2 以降と Java 25。Spigot と Folia では動きません。
  Paper 26.1.2、26.3、26.4.1 で動作を確認しています。
- サーバーが止まったら起動し直す仕組み（下の手順3）。

## 導入

ワールドを置き換えるプラグインなので、すでに遊んでいるワールドがあるときは、先にバックアップを取ってください。

1. [Releases](https://github.com/jukey17/HardcoreResetCycle/releases/latest) から `HardcoreResetCycle-<バージョン>.jar` をダウンロードし、サーバーの `plugins/` に置きます。
2. `server.properties` で `hardcore=true` にします。`level-seed` を空にすると毎回違うワールド、値を入れると毎回同じシードのワールドになります。
3. サーバーが止まったら、また起動するようにします。Docker の `restart: always`、systemd の `Restart=always`、ホスティングの自動再起動、または次のような起動スクリプトを使います。

   ```bash
   #!/usr/bin/env bash
   while true; do
     java -Xmx4G -jar paper.jar --nogui
     echo "10秒後に起動し直します。やめるには Ctrl+C を押してください"
     sleep 10
   done
   ```

4. サーバーを起動します。ログに `run 1 starts` と出れば動いています。導入した時点のワールドが1回目になります。
5. 告知を日本語にするときは、`plugins/HardcoreResetCycle/config.yml` の `language` を `ja` にして起動し直します。

## 設定

`plugins/HardcoreResetCycle/config.yml` にあり、起動時に読みます。値に誤りがあるときは、エラーを出して、直すまで誰も参加させません。

| 項目 | 既定値 | 内容 |
| --- | --- | --- |
| `language` | `en` | `lang/` にある文章のファイル。`en` と `ja` が付属し、書き換えられます |
| `rule` | `first-death-until-end` | `first-death`: 1人の死亡でリセット。`all-dead`: 参加者全員の死亡でリセット。`first-death-until-end`: 誰かがエンドに入るまでは1人、入ったあとは全員 |
| `countdown-seconds` | `10` | リセットまでの秒数（0〜300） |
| `after-reset` | `stop` | `stop`: サーバーを止める。`restart`: Paper に設定した再起動スクリプトを使う。上の起動し直す仕組みと `restart` を一緒に使うと、サーバーが二重に起動します。`external`: ワールドの作り直しをほかのプラグインに任せる（[プラグイン開発者向け](#プラグイン開発者向け)） |
| `archive.directory` | `hardcore-archives` | 終わったワールドの置き場。ワールドと同じディスクに置きます |
| `archive.keep` | `-1` | 残す数。`-1` はすべて残します。0以上にすると、超えた分の古いワールドを**削除**します |
| `carry-over` | `datapacks` | 新しいワールドへ写すもの。ワールドのディレクトリからの相対パス |
| `new-world-commands` | なし | 新しい回の最初に1度だけ実行するコマンド。ゲームルールの設定などに使います |

既定ではワールドがたまり続けるので、ディスクの空きに注意してください。

## コマンドと権限

| コマンド | 権限 | 既定 | 内容 |
| --- | --- | --- | --- |
| `/hardcore` | `hardcoreresetcycle.status` | 全員 | 回の状態を表示します |
| `/hardcore reset confirm` | `hardcoreresetcycle.reset` | OP | 誰も死んでいなくても、回を終わらせてリセットします |
| | `hardcoreresetcycle.exempt` | なし | この権限を持つ人は、参加者にも死亡者にも数えません。運営用です。OPにも、付けない限り適用されません |

## 知っておくこと

- その回に1度でも入った人が参加者です。ログアウト中の人も数えるので、全滅ルールのときに戻って来ない人がいると、リセットは起きません。そのときは `/hardcore reset confirm` を使います。
- 持ち物、進捗、統計、スコアボード、ゲームルールはワールドと一緒に新しくなります。ホワイトリスト、OP、BANは残ります。
- ほかのプラグインが作ったワールドも、Paper 26.1以降はワールドのディレクトリの中にあり、一緒にアーカイブへ移ります。残すものは `carry-over` に書きます。書いていないものがあると、起動時に警告が出ます。
- ほかのプラグインが `plugins/` に保存しているデータ（所持金、保護した土地など）は消しません。
- `dimensions/minecraft/<名前>/paper-world.yml` の設定は引き継がれません。`config/paper-world-defaults.yml` に書いてください。
- 移動や削除の対象は、このプラグインの記録があり、終わった回と一致するワールドだけです。ワールドがシンボリックリンクのときや、アーカイブの置き場が別のディスクのときは、何も動かさずにエラーを出し、誰も参加させません。
- 終わったワールドをアーカイブから戻して起動すると、誰も参加できません。続きを遊ぶときは、サーバーを止めて、ワールドの中の `hardcore_reset_cycle/` を消してから起動します。

## プラグイン開発者向け

ほかのプラグインから、回の状態を読む、リセットを待たせる、ワールドを独自の方法で作り直す、といった連携ができます。普通に使うだけなら必要ありません。APIはjarの中の `io.github.jukey17.hardcoreresetcycle.api` パッケージです。

jarを参照してコンパイルし、`paper-plugin.yml` に依存を書きます。

```yaml
dependencies:
  server:
    HardcoreResetCycle:
      load: BEFORE
      required: true
      join-classpath: true
```

`HardcoreReset` を `ServicesManager` から取得できます。今の回を返すほか、独自の理由で回を終わらせたり、文章の `<label>` に入る表示名を設定したりできます。

| イベント | 呼ばれるとき | できること |
| --- | --- | --- |
| `RunChangeEvent` | 回の状態が変わり、保存したあと | 参加者、死亡者、状態を読む |
| `ParticipantDeathEvent` | 参加者がその回で最初に死んだとき | |
| `SpectateStartEvent` | 死んだ人を生存者の近くへ移す前 | `waitFor` で待たせる |
| `RunEndEvent` | カウントダウンのあと、全員を切断する前 | `waitFor` で待たせる |
| `WorldResetEvent` | `after-reset: external` のときだけ、全員を切断したあと | `accept` でリセットを引き受ける |

`waitFor` には `CompletionStage` を渡します。待つのは最大30秒です。

`after-reset: external` にすると、このプラグインはワールドの移動もサーバーの停止も行わず、`archive` と `carry-over` も使いません。サーバーの停止、ワールドの作り直し、起動は、連携する側で行います。それまでは誰も参加できません。スクリプトへの依頼をファイルに書く例です。

```java
@EventHandler
void onReset(WorldResetEvent event) {
	try {
		Files.writeString(Path.of("reset-request"), event.getRun().number() + "\n");
		event.accept();
	} catch (IOException e) {
		getLogger().log(Level.SEVERE, "cannot write the request", e);
	}
}
```

引き受けるプラグインがないあいだは、エラーを出して、10秒ごとにイベントを呼び直します。

## ビルド

Java 25 で、次を実行します。`build/libs/` にjarができます。

```bash
./gradlew build
```

## リリース

`gradle.properties` の `version` を新しいバージョンにして、`main` に入れます。

GitHub Actionsがテストとビルドを行い、`v0.1.0` のようなタグを作って、jarとそのSHA-256を付けたReleaseを公開します。同じバージョンのタグがすでにあるときや、テストに失敗したときは公開しません。`0.2.0-beta.1` のようにハイフンの付いたバージョンは、プレリリースになります。

## ライセンス

[MIT License](LICENSE)
