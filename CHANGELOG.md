## [4.4.2](https://github.com/madgeek-arc/eosc-observatory/compare/4.4.1...4.4.2) (2026-09-18)


### Bug Fixes

* log errors from fire-and-forget post-thread-update tasks ([d112a52](https://github.com/madgeek-arc/eosc-observatory/commit/d112a527462f6494329c403928f5e4fe0f2cb2ac))

## [4.6.0](https://github.com/madgeek-arc/eosc-observatory/compare/4.5.1...4.6.0) (2026-12-15)


### Features

* **csv:** add validatedOnly to the external questions export ([2460579](https://github.com/madgeek-arc/eosc-observatory/commit/2460579ea62eaf50b06adacd5f871b3234c5dcd1))
* **csv:** add validatedOnly to the external questions export ([a56d037](https://github.com/madgeek-arc/eosc-observatory/commit/a56d0370b03fcf6d89137c3b84e9855ee63646bc))
* **db:** index survey answers by survey id and validated flag ([f2294b3](https://github.com/madgeek-arc/eosc-observatory/commit/f2294b398847aace6a2ec1baf0d5abeab1d151ab))
* **surveys:** change submission settings with PATCH /surveys/{id} ([9818cc5](https://github.com/madgeek-arc/eosc-observatory/commit/9818cc5c33bc189c30d318ca1fa5056bf40a67a1))
* **surveys:** count the answers of each survey with GET /answers/counts ([fe6bca0](https://github.com/madgeek-arc/eosc-observatory/commit/fe6bca099829588e5ffaaa807e849b1b24992763))


### Bug Fixes

* **analytics:** limit the requested months to 1–36 ([05575b4](https://github.com/madgeek-arc/eosc-observatory/commit/05575b45584457a10ecbb5df9b8e072f4b3309cb))
* **autosave:** skip versions when the answer is unchanged ([ac6a01a](https://github.com/madgeek-arc/eosc-observatory/commit/ac6a01a2c907689832c8436f5e7c771be36af030))
* **cache:** log only the survey answer drafts that are found ([4a60bc8](https://github.com/madgeek-arc/eosc-observatory/commit/4a60bc866b58cfc092a0aaf8351fdc4160534c59))
* **comments:** require access to the survey answer for comment operations ([3f1ff67](https://github.com/madgeek-arc/eosc-observatory/commit/3f1ff67d7c3e61ead0800666c5734316edb3dfc9))
* **config:** honour X-Forwarded-* headers from the reverse proxy ([522f1f8](https://github.com/madgeek-arc/eosc-observatory/commit/522f1f8d7913f28bae3cd5e02213afbf445fa061))
* **datasets:** require ADMIN to import or delete dataset entries ([96bfd3e](https://github.com/madgeek-arc/eosc-observatory/commit/96bfd3e8c54e4ec058ac8307268840200678107b))
* **documents:** restrict the documents CSV export and survey-answer URL extraction ([7b1a01d](https://github.com/madgeek-arc/eosc-observatory/commit/7b1a01daba9855ff4dfbd9ce9bde6180b9b50c85))
* **logging:** guard costly debug logs and stop logging exception messages as formats ([95e3e5b](https://github.com/madgeek-arc/eosc-observatory/commit/95e3e5b1dd780a2f20c2ccb7c433e1f2ece94dec))
* **logging:** log deleted permissions with the user pseudonymized ([735ded8](https://github.com/madgeek-arc/eosc-observatory/commit/735ded863604e0fd6c4a838a5767495db9109c20))
* **logging:** stop logging user emails with permissions ([5cc1cdf](https://github.com/madgeek-arc/eosc-observatory/commit/5cc1cdf1ebde388a97dcce55abb8df454d3c76ca))
* **logging:** stop printing Spring warnings twice on stdout ([c8dac65](https://github.com/madgeek-arc/eosc-observatory/commit/c8dac65537e7aa91e7bf35788bcb6929528aceec))
* **mail:** ask mail clients to keep the light colours ([a3ac0c5](https://github.com/madgeek-arc/eosc-observatory/commit/a3ac0c5299c95608d53659e6169d45ff7b884360))
* **mail:** build email links from the frontend base URL ([ec2b867](https://github.com/madgeek-arc/eosc-observatory/commit/ec2b86742b71b2b2a6905ce080289c65a5b47d16))
* **messaging:** allow thread replies only to participants ([391e998](https://github.com/madgeek-arc/eosc-observatory/commit/391e99837af1b022b60da82ef23ffb5fcb7e02b7))
* **news:** reject changes to news items of another stakeholder ([a2b6fbe](https://github.com/madgeek-arc/eosc-observatory/commit/a2b6fbe3f3f7243549eda845209c59d71a34ef16))
* **notifications:** send survey emails when a type has no settings ([831de0d](https://github.com/madgeek-arc/eosc-observatory/commit/831de0d2bddce6acffa06212f960906cd4abd110))
* **permissions:** grant survey answer permissions by survey state, add repair endpoint and drop publish ([84a3c9a](https://github.com/madgeek-arc/eosc-observatory/commit/84a3c9af0baa417e03d792ba1da4bee179a925c2))
* **permissions:** keep locked surveys read-only and grant group access per group ([bf8273f](https://github.com/madgeek-arc/eosc-observatory/commit/bf8273f09e996bdff668e4aa594df0a5ad01f908))
* **surveys:** check the stored survey type when a coordinator updates a survey ([d38bef7](https://github.com/madgeek-arc/eosc-observatory/commit/d38bef7f8a4cac651f8e5b87ef4192e8b0bd7bf4))
* **surveys:** return a summary from PATCH /surveys/{id} and warn when answer counts may miss surveys ([34a2407](https://github.com/madgeek-arc/eosc-observatory/commit/34a240723d830a97fa2b888706e384042b3208fe))
* **surveys:** return default settings for survey types with none saved ([86ba266](https://github.com/madgeek-arc/eosc-observatory/commit/86ba26683eca6836ee57a2025838d0b7020d5a9a))
* **websocket:** apply the removed field marker as a delete ([aeb8956](https://github.com/madgeek-arc/eosc-observatory/commit/aeb895651b5fd2d5e76c478fb64445ce788b5048))
* **websocket:** apply the removed field marker as a delete ([87d860d](https://github.com/madgeek-arc/eosc-observatory/commit/87d860dc3a0bd71c6dd29cd426c49e7893696af3))
* **websockets:** allow subscriptions to the error replies of survey answers ([6f6d852](https://github.com/madgeek-arc/eosc-observatory/commit/6f6d85260039b645c0341c98f600829fce49542f))
* **websockets:** authorize STOMP subscriptions and SockJS transport paths ([10127d8](https://github.com/madgeek-arc/eosc-observatory/commit/10127d8d3bb9b13d9a201e9a0dd671fb7208412b))
* **websockets:** return 401 on SockJS paths without a login session ([e61bf7b](https://github.com/madgeek-arc/eosc-observatory/commit/e61bf7b4b3b6710cfff1a34cdd734067cd9102f4))


### Refactoring

* **mail:** share one layout between the notification emails ([030f236](https://github.com/madgeek-arc/eosc-observatory/commit/030f236baa068db388b905a7a127a5d5fea5c2db))
* **mail:** use one template for message emails ([5058edc](https://github.com/madgeek-arc/eosc-observatory/commit/5058edc70ec50d32407cb37e460085535b3544c4))


### Performance Improvements

* **analytics:** request page views in parallel and cache them ([c35d361](https://github.com/madgeek-arc/eosc-observatory/commit/c35d36170b567424f8e04ffacf4fd1a817b4a2e0))
* **documents:** return only the facets requested with browseBy ([4583d26](https://github.com/madgeek-arc/eosc-observatory/commit/4583d26812dbc1f046fde857991c03bd5a1cf3de))
* **surveys:** add a light survey list and make answers info cheaper ([1d7d23b](https://github.com/madgeek-arc/eosc-observatory/commit/1d7d23ba94ee7fdfaff6e0dcdfcb208b9dcb95be))
* **surveys:** add a light survey list and make answers info cheaper ([e01b00f](https://github.com/madgeek-arc/eosc-observatory/commit/e01b00fdc55f6317e26827ba018b0fbce1144970))


### Documentation

* correct the documentation, remove repetition and add logging and WebSocket rules ([47bc76d](https://github.com/madgeek-arc/eosc-observatory/commit/47bc76d6c170055788b97c955371982077a0e522))

## [4.5.1](https://github.com/madgeek-arc/eosc-observatory/compare/4.5.0...4.5.1) (2026-11-04)


### Bug Fixes

* **config:** stop activating the mail-debug profile by default ([5b07cc7](https://github.com/madgeek-arc/eosc-observatory/commit/5b07cc7184789413797401eab995b192fcb3db55))
* **deps:** downgrade Tomcat to 10.1.61 to fix OAuth2 login redirects ([6d956c0](https://github.com/madgeek-arc/eosc-observatory/commit/6d956c0ea44ccdf4c3dbd1a0ebac6755b368b379))

## [4.5.0](https://github.com/madgeek-arc/eosc-observatory/compare/4.4.2...4.5.0) (2026-11-03)


### Features

* **erasure:** serialize group writes against purge via AOP lock ([137921d](https://github.com/madgeek-arc/eosc-observatory/commit/137921d6e56da99a08d5b8ac9932c2366759e7ac))
* **tsv:** mark paused and external questions in export headers ([9388101](https://github.com/madgeek-arc/eosc-observatory/commit/9388101b8018d19ec2093422d44cd4eac113c575))


### Bug Fixes

* **administrators:** let group members add and remove members ([a6b990a](https://github.com/madgeek-arc/eosc-observatory/commit/a6b990a9d7e7695c3b96a744c2bf8e8f4849f6de))
* **answers:** reject groups without a type on GET /answers/info ([2336bde](https://github.com/madgeek-arc/eosc-observatory/commit/2336bde6923c8b0b78b58c4bea75e0e10f226770))
* **answers:** require groupId on GET /answers/info ([dfc3073](https://github.com/madgeek-arc/eosc-observatory/commit/dfc3073c6b3191bfadd3bfa6f41f3b07462e9c46))
* bump registry version including embedding model warmup ([2636880](https://github.com/madgeek-arc/eosc-observatory/commit/2636880908cede1958cea370be87c2a84686d5b1))
* **cache:** restore package-private access to RedisCacheService.PREFIX ([c2ea8fd](https://github.com/madgeek-arc/eosc-observatory/commit/c2ea8fd34e1231fdc424a406c800e45b833aec52))
* **changelog:** point 4.4.1/4.4.2 commit links at their current main SHAs ([20ab3c6](https://github.com/madgeek-arc/eosc-observatory/commit/20ab3c6a4d43394296f0501fec9108a70180d368))
* **config:** default observatory.admins to none and pseudonymise permission debug logs with observatory.hmacSecret ([037c759](https://github.com/madgeek-arc/eosc-observatory/commit/037c759b397d8dedc4a2f95cae6f38e5bf62772f))
* **erasure:** re-authorize live survey-answer edits over WebSocket per message ([e5b0774](https://github.com/madgeek-arc/eosc-observatory/commit/e5b0774148bce14bcaa1c55b98b1383196c45955))
* **erasure:** re-authorize live survey-answer edits over WebSocket per message ([2e1a2d2](https://github.com/madgeek-arc/eosc-observatory/commit/2e1a2d20e620c064aef1f58a41c8381ae26874a8))
* export the latest answer per stakeholder for date ranges ([a58bc84](https://github.com/madgeek-arc/eosc-observatory/commit/a58bc84aef8d7c141de844d67665595fce20559d))
* export the latest answer per stakeholder for date ranges ([73e88d2](https://github.com/madgeek-arc/eosc-observatory/commit/73e88d2a98932a7849b5b54bdda0416aa52fdd3f))
* **import:** match answers to questions by their level in the answer ([3148b65](https://github.com/madgeek-arc/eosc-observatory/commit/3148b658b6752f0a7f0d90e43f4894d76cdd52d1))
* **import:** set an empty answer when there is no previous answer ([321d0dd](https://github.com/madgeek-arc/eosc-observatory/commit/321d0dde4a5e5f4e2a5ff2034894d76e18bfe323))
* **import:** skip paused, deprecated and deleted answers ([4e0a1e2](https://github.com/madgeek-arc/eosc-observatory/commit/4e0a1e26f077517668ed76bf72fceb112000128a))
* **invitations:** accept invitation when the user already exists ([a5f8492](https://github.com/madgeek-arc/eosc-observatory/commit/a5f84921ca790ca05e5efb09a7b20b49d1c596a1))
* list countries by their latest validated answer ([9a28e24](https://github.com/madgeek-arc/eosc-observatory/commit/9a28e24a4963871148079cbdffd428666eae7773))
* list countries by their latest validated answer ([77ef052](https://github.com/madgeek-arc/eosc-observatory/commit/77ef0528040c5e2c3635c9f086cfdff7956b4723))
* **logging:** log resource ids instead of whole objects ([8e66f38](https://github.com/madgeek-arc/eosc-observatory/commit/8e66f38e99c08ee36b8439e08c15fce32655115e))
* **logging:** stop writing user emails to mail-debug and error logs ([cb06bb7](https://github.com/madgeek-arc/eosc-observatory/commit/cb06bb737ec75600ad2b56e2cd426f53fd010f66))
* **mailer:** send the optional mailer API key and don't retry failed SMTP deliveries ([78f06c4](https://github.com/madgeek-arc/eosc-observatory/commit/78f06c4cb872ccd6d5fb7c580d18229c77c045db))
* **mailer:** stop retrying read timeouts to avoid duplicate deliveries ([1c30e82](https://github.com/madgeek-arc/eosc-observatory/commit/1c30e82339a6ea76d92456015fd8a684b63abc66))
* **messaging:** require thread participation for read receipts, the sender's own email for new threads, and the ADMIN authority for thread updates ([a103213](https://github.com/madgeek-arc/eosc-observatory/commit/a103213128e213e240286d2ae03bd5a35fe3309f))
* **security:** restrict embedded registry endpoints to ADMIN and require login for the catalogue data proxy ([a91246f](https://github.com/madgeek-arc/eosc-observatory/commit/a91246f2f57f72483dfa31687013594395865e78))
* **security:** send CORS headers only to configured origins ([ee611e1](https://github.com/madgeek-arc/eosc-observatory/commit/ee611e17955c79f544fa981a294cc03903f3a2c8))
* **security:** show health details to administrators only ([8444cf7](https://github.com/madgeek-arc/eosc-observatory/commit/8444cf7824eb0d56501e9e5342e9a0558a8bed3a))
* **security:** stop logging raw Authentication objects ([e8f9198](https://github.com/madgeek-arc/eosc-observatory/commit/e8f9198d8db7d76399e9318726f5a5894ac1f7f4))
* **survey:** don't record 'unknown' editor in history ([405a011](https://github.com/madgeek-arc/eosc-observatory/commit/405a011e2ef8069710ecddd28349c51a8b50e968))
* **survey:** persist survey answer updates once instead of twice ([a1d2df1](https://github.com/madgeek-arc/eosc-observatory/commit/a1d2df115c75304f88ef29ecf27ddbb12b085f49))
* **surveys:** skip the type filter when browsing answers without a group ([8c6df16](https://github.com/madgeek-arc/eosc-observatory/commit/8c6df161589fd447b40523102ed11313c26a1b0d))
* **test:** update stale Redis key prefix fixtures to match the renamed constant ([2de1fab](https://github.com/madgeek-arc/eosc-observatory/commit/2de1fabf2ab080260802cbfec702de59b3a6a732))
* update registry-core.version to release version ([ce2c211](https://github.com/madgeek-arc/eosc-observatory/commit/ce2c211aab2a667bc12ec0f9caeb16848f0f2667))
* update schema of survey_settings resource type ([4507ecc](https://github.com/madgeek-arc/eosc-observatory/commit/4507eccbb05a30d5995c0373f123eb9d48a7006f))
* update SurveyCSVConverterTest for validatedOnly parameter ([58543a8](https://github.com/madgeek-arc/eosc-observatory/commit/58543a84ebb9ebcdd7136c865227bf5ab567c833))
* **websockets:** log session activity at debug level with pseudonymised users ([6ed624b](https://github.com/madgeek-arc/eosc-observatory/commit/6ed624b25cbd52681c1fea695270a373f27879de))


### Refactoring

* **dashboards:** generalize indicator widgets into code-scoped dashboard defaults and overrides ([050a7ee](https://github.com/madgeek-arc/eosc-observatory/commit/050a7ee883d5a97dbad4a1721a3fe5b31c9cc8ed))
* **erasure:** give erasure its own package and persistence unit ([1595332](https://github.com/madgeek-arc/eosc-observatory/commit/15953327b0a4cd4fc7b051b26393cc0cef0dc015))
* **invitations:** use encrypted stateless tokens, support any group and email the invitee ([7d8dd8c](https://github.com/madgeek-arc/eosc-observatory/commit/7d8dd8c3f9ae89cfb0ba7cb19884b5044af216a1))
* **mailer:** replace RestTemplate with RestClient ([0241490](https://github.com/madgeek-arc/eosc-observatory/commit/0241490e3a1a3cdc2fd47c2c09c60f31b5b78abf))
* rename ErasureSubjectReference to UserPseudonymizer ([a24adc1](https://github.com/madgeek-arc/eosc-observatory/commit/a24adc11a564733e06eb6b8b28c27f09aa9e72f0))
* **survey:** use FieldType enum instead of string comparison ([c0a2096](https://github.com/madgeek-arc/eosc-observatory/commit/c0a2096e54facfdbb252b74be2e04e7dc741ed33))


### Documentation

* add a security policy and rename security.md to security-model.md ([ad9dc4e](https://github.com/madgeek-arc/eosc-observatory/commit/ad9dc4e443bc99add7c195ec36cdea519c74aae4))
* add README, architecture and integration documentation ([fda8f8b](https://github.com/madgeek-arc/eosc-observatory/commit/fda8f8b10fc281c8baa7822d085ff45185975e82))
* complete repository documentation ([51ce88b](https://github.com/madgeek-arc/eosc-observatory/commit/51ce88b48bc27c07d53475ae5081582c4fd77270))
* drop the status field from the README metadata ([1376634](https://github.com/madgeek-arc/eosc-observatory/commit/1376634466955301e1b6f3476be0ea0742180fba))
* replace the README metadata table with prose ([0303f3a](https://github.com/madgeek-arc/eosc-observatory/commit/0303f3aec1c19598a32dba42362eae3ad60777a8))

## [4.4.1](https://github.com/madgeek-arc/eosc-observatory/compare/4.4.0...4.4.1) (2026-09-11)


### Bug Fixes

* allow coordinators to update stakeholder users ([8c0515f](https://github.com/madgeek-arc/eosc-observatory/commit/8c0515f0a9d2ed9e27bcbcd6601e2a5a63eb21ba))
* compare TypeInfo.getType() == FieldType.composite instead of string equals ([39a9490](https://github.com/madgeek-arc/eosc-observatory/commit/39a949040ba4ca5c5da9e6a5b9bcd5a70f73a454))
* null-guard user id/email lookups in survey history and CSV export ([de60b25](https://github.com/madgeek-arc/eosc-observatory/commit/de60b252a07d777d1ddca0fa54a5992239a15d26))
* throw error instead of hiding it ([8d72803](https://github.com/madgeek-arc/eosc-observatory/commit/8d728035e1109bb52cb83809e3c8e384ab435c21))
* use setter to set email so it will be lowercased ([23183ca](https://github.com/madgeek-arc/eosc-observatory/commit/23183ca2008be23cf564ff89fbaa28071b63e3c4))

## [4.4.0](https://github.com/madgeek-arc/eosc-observatory/compare/4.3.0...4.4.0) (2026-05-21)


### Features

* add method returning public news of a stakeholder ([dd6e599](https://github.com/madgeek-arc/eosc-observatory/commit/dd6e59945d28ac5aa923a54baaf9f02324f2ea01))
* add method returning views for the provided path ([d7add13](https://github.com/madgeek-arc/eosc-observatory/commit/d7add13aa050f747d0d782b9dd02272d8089f818))


### Bug Fixes

* pageviews now returns correct number of months ([2ef7831](https://github.com/madgeek-arc/eosc-observatory/commit/2ef783105650bb5ad9bef7ee6fdfddbc3779f34a))
* permit STOMP DISCONNECT frames to avoid Spring Security access denied warnings ([8b1c098](https://github.com/madgeek-arc/eosc-observatory/commit/8b1c098a872fd0b7ef88dc0adced1ff037526737))

## [4.3.0](https://github.com/madgeek-arc/eosc-observatory/compare/4.2.1...4.3.0) (2026-04-01)


### Features

* Adds validation in news API request bodies ([e7ce60c](https://github.com/madgeek-arc/eosc-observatory/commit/e7ce60c3ed3aa46858bacccfc82f8a031845b586))
* Creates API method to update NewsItem status and active fields. ([a0abb02](https://github.com/madgeek-arc/eosc-observatory/commit/a0abb0240678dc06dc4f70e1aa013196fbd0ddc1))
* Creates news item delete method for stakeholder members ([4e73c8b](https://github.com/madgeek-arc/eosc-observatory/commit/4e73c8b8c5fc2ab22043e77270a8f19c8e05f479))
* **news:** Adds NewsItem class and crud methods accessible by admins and stakeholder members. ([48489ed](https://github.com/madgeek-arc/eosc-observatory/commit/48489eda3c76cdadf39d29b9dc9d653a0b7bf9cd))


### Bug Fixes

* Adds missing @EnableScheduling annotation ([c9c2cec](https://github.com/madgeek-arc/eosc-observatory/commit/c9c2cec546c764ff2e1a77f5012cd4ac37c2fdb0))
* Allow both GET and POST logout endpoints ([e38b328](https://github.com/madgeek-arc/eosc-observatory/commit/e38b32883bcc136914fd968490e86d7c71131805))
* Corrects canWrite() method ([05e6b4c](https://github.com/madgeek-arc/eosc-observatory/commit/05e6b4cef60e77ea9eb3840dcba0926248431a41))
* Corrects security expression in News controller ([5b75b63](https://github.com/madgeek-arc/eosc-observatory/commit/5b75b6324ca53984fa0f22026673344d21dcc8d4))
* Ensures that only one answer may be created per survey ([da8675f](https://github.com/madgeek-arc/eosc-observatory/commit/da8675f068d7ddce54e0e6bcff6fa9c079b29266))
* Override equals and hashCode methods ([8913d3b](https://github.com/madgeek-arc/eosc-observatory/commit/8913d3b25f20ce77b73ed63a207fd90706b10416))
* Reuse existing survey answers when generate method finds them ([27c2731](https://github.com/madgeek-arc/eosc-observatory/commit/27c2731baf90123b357cc08d23819d9f45fa4da8))
* When user is missing from db assigns 'unknown' to the fullname ([e439d38](https://github.com/madgeek-arc/eosc-observatory/commit/e439d380e433c1b79ee3276b012783b355f2e7c2))


### Performance Improvements

* **analytics,pageviews:** Changes method to request pageviews per month instead of per day ([57c42ad](https://github.com/madgeek-arc/eosc-observatory/commit/57c42ad69dca84842e674d0c5aa75b4948ea132a))
* Replaces synchronized method with more fine-grained resource locking. ([78d34e4](https://github.com/madgeek-arc/eosc-observatory/commit/78d34e4dff164b0a53b9fbc74118b414d688f2ee))


### Miscellaneous Chores

* release 4.3.0 ([9bac44e](https://github.com/madgeek-arc/eosc-observatory/commit/9bac44e3114a2a98c8fddb7a64b5e046e827480c))

## [4.1.0](https://github.com/madgeek-arc/eosc-observatory/compare/4.0.0...4.1.0) (2026-02-19)

### Features

* Adds creation date in thread and returns threads ordered on get methods ([e53902e](https://github.com/madgeek-arc/eosc-observatory/commit/e53902e966a9af4428273f4655de31afb6631380))
* Adds model name in metadata and functionality to regenerate document if different model is set ([e83ab4d](https://github.com/madgeek-arc/eosc-observatory/commit/e83ab4d336db55cdda54d394beaeb857b96a951b))
* Adds submission start/close dates to SurveyAnswerInfo. ([efe07fe](https://github.com/madgeek-arc/eosc-observatory/commit/efe07fea1a53efb53be03a9a39257b6bc68c7336))
* Adds target to comments and mentions to messages ([6772453](https://github.com/madgeek-arc/eosc-observatory/commit/67724535ff9bdab488308c4b80134eb8c8ea2c54))
* Creates domain classes and persistence for commenting ([36570d1](https://github.com/madgeek-arc/eosc-observatory/commit/36570d14d7db122fbd2e0dee25163d69034d920f))
* Enables authorization when retrieving documents from resources-registry ([7fc4b8a](https://github.com/madgeek-arc/eosc-observatory/commit/7fc4b8a72f3a2331975d0421b7d02ca0b958d94a))
* Introduces csrf protection ([37124a4](https://github.com/madgeek-arc/eosc-observatory/commit/37124a418e692ea942a52d442e9a6106bf3f9b6f))
* Members of a group are sorted ([c35323d](https://github.com/madgeek-arc/eosc-observatory/commit/c35323d0c81a0b9eca5fbe976a88a1a671c22064))
* Public method returning stakeholder managers' basic information ([3bfeb82](https://github.com/madgeek-arc/eosc-observatory/commit/3bfeb829cc256995c3283d48bda5905adc3cd6ef))
* Resources registry document generation for surveyId ([3511e10](https://github.com/madgeek-arc/eosc-observatory/commit/3511e100d96bb0dbc3529af7df269137af3a3d15))
* **resources-registry,recommendations:** Implements recommendation mechanism for resources-registry ([7a89c50](https://github.com/madgeek-arc/eosc-observatory/commit/7a89c507504f8d6ce174d135f07e70dd2d1d842d))
* Updates catalogue dependency ([17b783b](https://github.com/madgeek-arc/eosc-observatory/commit/17b783b09757b601d4dab72d6484f4710ce92daa))

### Bug Fixes

* Adds authorization to non-approved document recommendations ([59b74eb](https://github.com/madgeek-arc/eosc-observatory/commit/59b74eb801d8b799b41d0ffe33705b3a00984826))
* Adds exception handler for failures ([52925ba](https://github.com/madgeek-arc/eosc-observatory/commit/52925ba7145070dc5690427cea97903bf926cfa2))
* adds json annotations to fix comment creation ([2a9b5fc](https://github.com/madgeek-arc/eosc-observatory/commit/2a9b5fc57102de593f7f6116072e4b6d7a7361c7))
* Adds property fixing registry dump ([1fd0329](https://github.com/madgeek-arc/eosc-observatory/commit/1fd0329042fb468865f9739d2ddbddcf62872bda))
* Administrators can retrieve survey answers info ([28c8ae0](https://github.com/madgeek-arc/eosc-observatory/commit/28c8ae06ce253eb6eb744d08a59ae2d99bc7d7fe))
* Assigns permission to admins to generate answers ([43fba43](https://github.com/madgeek-arc/eosc-observatory/commit/43fba437ef33e01b8d01c92f824c02905ea40eb8))
* Bumps registry dependency version ([5f9c9b9](https://github.com/madgeek-arc/eosc-observatory/commit/5f9c9b945436d8e4faebcf6e8e4b59d0f0ac34e2))
* Calls save() method when editing a comment ([d6f84c0](https://github.com/madgeek-arc/eosc-observatory/commit/d6f84c0410148bb0744a4cfd2e93c4fc6b995496))
* Changes user group permissions ([c5fd08a](https://github.com/madgeek-arc/eosc-observatory/commit/c5fd08a01084062067d1efab186a1e208daabc70))
* Checks for null mentions ([e3cba66](https://github.com/madgeek-arc/eosc-observatory/commit/e3cba6607c575ba3cafbd914bf70b2572d07c55b))
* Correction in security expression ([cae1ccc](https://github.com/madgeek-arc/eosc-observatory/commit/cae1ccc3bdd3f44af6592e8b854208fed9e995a4))
* corrects targetId type from UUID to String ([be678c6](https://github.com/madgeek-arc/eosc-observatory/commit/be678c65f81f7706f4e63afcff4c10ff1dc76df8))
* Corrects topic sending deleted comment threads ([1835c51](https://github.com/madgeek-arc/eosc-observatory/commit/1835c519a5eebfe49adc81ba1cd79cfc39327fa7))
* Creates cookie with csrf token and enables csrf in swagger-ui ([d8ce636](https://github.com/madgeek-arc/eosc-observatory/commit/d8ce636802070627a701fd2a99ddd303f6a85940))
* Creates metadata class specifically for the resources registry ([e440329](https://github.com/madgeek-arc/eosc-observatory/commit/e44032966219ba059ac012dd97a57b758abe4a2b))
* Deleting comment thread sends to separate topic ([197515b](https://github.com/madgeek-arc/eosc-observatory/commit/197515b7fb273cc04b2a1a7e28ea8ef8aadd2259))
* Fixes case where infinite loop might occur ([ffb5666](https://github.com/madgeek-arc/eosc-observatory/commit/ffb5666c68ebced6ad63006f9b60411f1bd992d8))
* Public method returning stakeholder managers ignores users with missing name and surname ([76e6dcf](https://github.com/madgeek-arc/eosc-observatory/commit/76e6dcf382c9f64fdebd3cd177e4bd40d6f5c9fc))
* Secures generic controller ([a3884a9](https://github.com/madgeek-arc/eosc-observatory/commit/a3884a9c10660a0bc5428bd767d773f0394910d8))
* Secures methods retrieving documents by id and migrating to another resource type ([356ff88](https://github.com/madgeek-arc/eosc-observatory/commit/356ff88ef389212bbd4e437c37bfee98e2a5a282))
* Secures update/delete actions on comments ([4aa5949](https://github.com/madgeek-arc/eosc-observatory/commit/4aa5949020315bb686bbb900fb60e9c922bf7999))
* **security:** Removes access token from cookie ([0feccf9](https://github.com/madgeek-arc/eosc-observatory/commit/0feccf90eac7fb9f27cd5c953439816d4ea15be5))
* Updates registry dependency fixing issue of lazy initialization of resource type aliases - removed workaround properties ([3da55db](https://github.com/madgeek-arc/eosc-observatory/commit/3da55dbbe302cee838d67cfebcea1d9c5db4c8cf))
* Updates resources-registry document generation template ([0dd3149](https://github.com/madgeek-arc/eosc-observatory/commit/0dd3149e448f2d1239754904eee2e6e29b1e3137))
* Updating a document sets 'curated' flag to true ([7059b69](https://github.com/madgeek-arc/eosc-observatory/commit/7059b69426a7c1fb7097a4d94ea8a26b2a942bc4))
* Updating a message method uses findWithCommentById() method which initializes the comment thread - fixes lazy initialization outside of session when mapping to dto ([ba39258](https://github.com/madgeek-arc/eosc-observatory/commit/ba39258da2ccaceb1096d6d629d364aff20ad48f))

## [4.0.0](https://github.com/madgeek-arc/eosc-observatory/compare/3.2.0...4.0.0) (2025-12-23)

### ⚠ BREAKING CHANGES

* Changes API responses to json

### Features

* add most informative paragraphs to Document ([cc01010](https://github.com/madgeek-arc/eosc-observatory/commit/cc0101089cc1ad30acb43989cbcbaa27bf83e43e))
* add status property ([912e89c](https://github.com/madgeek-arc/eosc-observatory/commit/912e89cc91969502197eed3e6e5ca3adcf0a8445))
* adds read/write security methods for documents ([028bffc](https://github.com/madgeek-arc/eosc-observatory/commit/028bffc7d8aaab1124cb5b368c0bc722917b2b65))
* adds status field and authorization in resources registry controller ([8431331](https://github.com/madgeek-arc/eosc-observatory/commit/84313319662529ad2817ad25051cfa5c44344367))
* enables document status changes for admins ([b74b537](https://github.com/madgeek-arc/eosc-observatory/commit/b74b53750336fa143eb24353108568f10fd33061))
* enables filtering private fields from wrapped responses ([7495dd3](https://github.com/madgeek-arc/eosc-observatory/commit/7495dd37189d9734dc1f667b9d42c5065bb620f7))
* Extract survey answer urls and create documents for them ([42776b8](https://github.com/madgeek-arc/eosc-observatory/commit/42776b83c75c5648342758f3f75c9e27aa707560))
* generate documents from urls ([dd55ed0](https://github.com/madgeek-arc/eosc-observatory/commit/dd55ed055283dfa70f2cc5417cbe7cae6a7f6a07))
* replaces old request logging mechanism ([c42f9b2](https://github.com/madgeek-arc/eosc-observatory/commit/c42f9b2279691168ceacc64d1366ed8977ff61fd))
* resources registry controller returns documents with highlights based on keyword search ([7b17fba](https://github.com/madgeek-arc/eosc-observatory/commit/7b17fba9e4fb2eba2338ded56c86a0fb92267af0))
* returns documents with highlights ([2b3a313](https://github.com/madgeek-arc/eosc-observatory/commit/2b3a3130f5b0e21463dec2cbbadb06daa0875193))
* **tsv:** Create method converting documents to .tsv ([8c07af7](https://github.com/madgeek-arc/eosc-observatory/commit/8c07af7cc21dc0c9fc296f4fb193b10c463d8cae))
* update resources-registry document information ([d18625f](https://github.com/madgeek-arc/eosc-observatory/commit/d18625f290928699b83f1801c85fbdb463847746))

### Bug Fixes

* add authorization to methods generating documents ([11c1537](https://github.com/madgeek-arc/eosc-observatory/commit/11c1537c17f9ddb8df8a8407b49491281c0d8d62))
* add metadata user and status ([2672653](https://github.com/madgeek-arc/eosc-observatory/commit/26726538035ed28f92ba29d3a5842e7e8bece738))
* corrects condition throwing exception ([024d348](https://github.com/madgeek-arc/eosc-observatory/commit/024d348f30cea756e45bcde468697c3577844d35))
* increase resilience and set paragraphsEn when content already in english ([9480d06](https://github.com/madgeek-arc/eosc-observatory/commit/9480d06a4b2df09cd776dd6cb91c1e9cb98dc790))
* makes GET calls in forms controller public ([27c4bff](https://github.com/madgeek-arc/eosc-observatory/commit/27c4bff7c724062a51ce01f93a091bd56073a7dc))
* **security:** remove auth log ([6ca5e05](https://github.com/madgeek-arc/eosc-observatory/commit/6ca5e05aaffa4cf22b087e9e47a3d2cd36ec5b5f))
* status and source ([777c325](https://github.com/madgeek-arc/eosc-observatory/commit/777c3255905b866bcf3a5d81713bf9985cd43101))

### Code Refactoring

* Change API responses to json ([8d86d7f](https://github.com/madgeek-arc/eosc-observatory/commit/8d86d7f9d5bb520229ef0fb657f521d6a92a1e35))

## [3.2.0](https://github.com/madgeek-arc/eosc-observatory/compare/3.1.0...3.2.0) (2025-07-03)

### Bug Fixes

* update user sub if changed ([2b4cf70](https://github.com/madgeek-arc/eosc-observatory/commit/2b4cf703417b860318e98b5951ea8e8c161c6474))

## [3.1.0](https://github.com/madgeek-arc/eosc-observatory/compare/3.0.0...3.1.0) (2025-06-16)

## [3.0.0](https://github.com/madgeek-arc/eosc-observatory/compare/2.8.4...3.0.0) (2025-02-18)

### ⚠ BREAKING CHANGES

* change group id and package names
* 1. Incompatible Flyway migrations introduced by 'registry' dependency.
Database must be backed up and migrated manually.
2. Resource Types' 'indexMapperClass' field must be manually changed to 'gr.uoa.di.madgik.registry.index.DefaultIndexMapper'. A dump-restore procedure is suggested.

* build(java,spring-boot,registry,catalogue)\!: bump java, spring-boot, registry, catalogue versions ([7c8f377](https://github.com/madgeek-arc/eosc-observatory/commit/7c8f3775216468144fde578817b9419307ad74a7))

### Features

* remove deprecated fields when importing from previous year ([d1f5c46](https://github.com/madgeek-arc/eosc-observatory/commit/d1f5c466b270e4c87f512f4e50ae783673fea5e2))

### Bug Fixes

* correct configuration for datasets datasource ([8ae1a73](https://github.com/madgeek-arc/eosc-observatory/commit/8ae1a739fbbeb25dca358f2849e470e72a95765b))
* correct request matchers for authorization ([af7e2c4](https://github.com/madgeek-arc/eosc-observatory/commit/af7e2c45587ba3c0f32147d97eea3aa80ccb27a3))
* remove deprecated fields from exported csv and fix list of editors ([7911f0a](https://github.com/madgeek-arc/eosc-observatory/commit/7911f0a70bc12d8710105254c773b1dbf187dc4b))
* remove extension of Logs Controller and properly handle authentication in filter chain ([f2c15ab](https://github.com/madgeek-arc/eosc-observatory/commit/f2c15ab47f07a787bb98326f119b8808830ac5d9))
* replace deprecated configuration ([71d0c66](https://github.com/madgeek-arc/eosc-observatory/commit/71d0c663bf51fe4d93428ff0cb983034111efa0e))
* replace impl class with interface ([d0d973e](https://github.com/madgeek-arc/eosc-observatory/commit/d0d973eb171a610c42eda07a7172320b6c7f9f50))
* restore redis configuration ([09e510b](https://github.com/madgeek-arc/eosc-observatory/commit/09e510b9edabb9ef44ca89acdd54b9b444630c09))
* security configuration ([fca03a8](https://github.com/madgeek-arc/eosc-observatory/commit/fca03a87f7c3c610e7394eee020bde8d2bc90b11))
* set bean primary to avoid autoconfiguration conflicts ([0d4e4be](https://github.com/madgeek-arc/eosc-observatory/commit/0d4e4be07fec0716bebc229bb20d113fbd0c7eb8))
* spel expression ([df78e43](https://github.com/madgeek-arc/eosc-observatory/commit/df78e43c493133d2d0c486fa0d2672cf54640099))
* **stakeholders:** fix authorization spel when retrieving stakeholders ([b11cad8](https://github.com/madgeek-arc/eosc-observatory/commit/b11cad805423a284f6b147b6b22ecece95f31c60))

### Reverts

* Revert "refactor: add qualifier for jpa properties" ([ce3370b](https://github.com/madgeek-arc/eosc-observatory/commit/ce3370babb5443b7b356d555d320fb8fbeb36cbe))

### Code Refactoring

* change group id and package names ([484b78d](https://github.com/madgeek-arc/eosc-observatory/commit/484b78de1290c1656e2c572c5c54bb15e244a53a))
