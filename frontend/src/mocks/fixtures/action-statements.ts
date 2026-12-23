import type { ActionConsentStatement } from "@/features/consents"

/** The statements contract-service has in force; tests/consent-statements.test.ts compares them with its files. */
export const SERVER_ACTION_STATEMENTS: ActionConsentStatement[] = [
  {
    code: "CANCEL_ACTIVATION_AS_BUYER",
    actionType: "CANCEL_ACTIVATION",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi xác nhận yêu cầu huỷ hợp đồng có mã vân tay hiển thị bên dưới vì tiền cọc chưa khoá được, hiểu rằng khi đủ điều kiện hợp đồng sẽ chấm dứt, tiền cọc đã khoá được hoàn về đúng chủ và không bên nào bị phạt, với tư cách bên mua, và đồng ý xác nhận bằng mã OTP gửi tới email của tôi.",
    templateHash:
      "9645f8145122cc01845693fb48930bccce37e76c05de9bcf8e769fcafd91d93a",
  },
  {
    code: "CANCEL_ACTIVATION_AS_SELLER",
    actionType: "CANCEL_ACTIVATION",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi xác nhận yêu cầu huỷ hợp đồng có mã vân tay hiển thị bên dưới vì tiền cọc chưa khoá được, hiểu rằng khi đủ điều kiện hợp đồng sẽ chấm dứt, tiền cọc đã khoá được hoàn về đúng chủ và không bên nào bị phạt, với tư cách bên bán, và đồng ý xác nhận bằng mã OTP gửi tới email của tôi.",
    templateHash:
      "454017ffceaff822f97ce3a1e295ac15943ebecfdfca78b9e3f029bdc1d9a380",
  },
  {
    code: "CLAIM_FORCE_MAJEURE_AS_SELLER",
    actionType: "CLAIM_FORCE_MAJEURE",
    role: "SELLER",
    statementVersion: "1.1",
    text: "Tôi xác nhận đợt giao này bị ảnh hưởng bởi sự kiện bất khả kháng như đã khai; ngày tôi biết sự kiện, khối lượng còn giao được và lý do báo trễ (nếu có) là đúng sự thật, và bằng chứng đính kèm là thật. Tôi hiểu bất khả kháng chỉ được công nhận sau khi Trọng tài của nền tảng xem xét; nếu bị bác, đợt giao tiếp tục theo hợp đồng và tôi chỉ được khai lại một lần. Khai sai sự thật có thể bị xử lý theo hợp đồng và pháp luật.",
    templateHash:
      "5bbbcea1de3a535705098698c3db775ec745663590c25a8ca4b08db628c73d40",
  },
  {
    code: "CONCEDE_DISPUTE_AS_BUYER",
    actionType: "CONCEDE_DISPUTE",
    role: "BUYER",
    statementVersion: "1.1",
    text: "Tôi rút báo lỗi / chấp nhận vị thế của bên bán cho đợt giao này: bên bán nhận [X] đồng, tôi được hoàn [Y] đồng. Tôi hiểu việc này không làm lại được, giám định đang chờ (nếu có) bị huỷ, và lần báo lỗi này được tính là báo lỗi không thành. Nếu giám định đã được giao quá 4 giờ, hoặc đã làm mà chưa kết luận được, tôi được ghi nhận là bên chịu phí giám định; AgriContract không thu khoản phí này.",
    templateHash:
      "5c773aaee44e482386f8d788c29751f0b51a50f5b1a65f26fb14a959597a3f77",
  },
  {
    code: "CONCEDE_DISPUTE_AS_SELLER",
    actionType: "CONCEDE_DISPUTE",
    role: "SELLER",
    statementVersion: "1.1",
    text: "Tôi chấp nhận vị thế của bên mua cho đợt giao này: tôi nhận [X] đồng, bên mua được hoàn [Y] đồng. Tôi hiểu việc này không làm lại được, giám định đang chờ (nếu có) bị huỷ, và nếu vị thế này có lỗi thì tôi chịu phạt và khoá uy tín theo chính sách. Nếu giám định đã được giao quá 4 giờ, hoặc đã làm mà chưa kết luận được, tôi được ghi nhận là bên chịu phí giám định; AgriContract không thu khoản phí này.",
    templateHash:
      "197ece6e5e9f79b16411aa93e6bd7fdbb4d83d781d610543c3ff67adde201963",
  },
  {
    code: "CONFIRM_CLEAN_RECEIPT_AS_BUYER",
    actionType: "CONFIRM_CLEAN_RECEIPT",
    role: "BUYER",
    statementVersion: "1.1",
    text: "Tôi xác nhận lô hàng của đợt giao này đạt yêu cầu, với số cân bên bán khai [S] kg và bên mua cân [B] kg, và đồng ý tất toán đợt theo khối lượng tính tiền hệ thống tính. Sau khi xác nhận, đợt này được tất toán và không báo lỗi lại trên AgriContract được; quyền khiếu nại theo pháp luật ngoài nền tảng không bị ảnh hưởng.",
    templateHash:
      "1a08a64be2cf40c9fbbd3f101a934804df643ce419cf9484d322f1d94f27f813",
  },
  {
    code: "CONTEST_MILESTONE_FLAG_AS_SELLER",
    actionType: "CONTEST_MILESTONE_FLAG",
    role: "SELLER",
    statementVersion: "1.1",
    text: "Tôi không đồng ý với báo lỗi của bên mua và yêu cầu giám định độc lập. Tôi hiểu kết quả giám định là căn cứ tất toán đợt này, và bên không được kết quả giám định ủng hộ được ghi nhận là bên chịu phí giám định theo hợp đồng; AgriContract không thu khoản phí này.",
    templateHash:
      "d442dc6de99f5cfe52c27afe28c8057c8784f65846bd641fecb022fcbfc1c43a",
  },
  {
    code: "DECLARE_SELLER_WEIGHT_AS_SELLER",
    actionType: "DECLARE_SELLER_WEIGHT",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi xác nhận lô hàng của đợt giao này đã được cân với khối lượng [X] kg như tôi nhập, ảnh đính kèm là ảnh chụp thật của lần cân đó, và tôi chịu trách nhiệm về số liệu đã khai.",
    templateHash:
      "fd2d6a17b6b220a53217fd48c7e7cc1e3a59c4485b88375bcbb34f9721db4cc8",
  },
  {
    code: "FLAG_MILESTONE_ISSUE_AS_BUYER",
    actionType: "FLAG_MILESTONE_ISSUE",
    role: "BUYER",
    statementVersion: "1.1",
    text: "Tôi báo lô hàng của đợt giao này có vấn đề về [khối lượng/chất lượng]. Tôi hiểu đây mới là báo lỗi: tiền của đợt vẫn được giữ cho tới khi bên bán phản hồi hoặc có kết quả giám định. Tôi cam kết giữ riêng lô hàng này, không sử dụng hay trộn với hàng khác, cho tới khi giám định xong.",
    templateHash:
      "80ca96ef4e4139a56ad9d4cc81a8501ea394058edc7ccc7988722ff293114cea",
  },
  {
    code: "RECORD_BUYER_RECEIPT_AS_BUYER",
    actionType: "RECORD_BUYER_RECEIPT",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi xác nhận đã nhận lô hàng của đợt giao này và cân được [X] kg như tôi nhập, ảnh đính kèm là ảnh chụp thật của lần cân đó. Tôi hiểu số này không sửa được sau khi gửi.",
    templateHash:
      "1b0959897e3ce72a8787d1820c8be9abb6c34b0b53623834f43bd5d9cc4cb49e",
  },
  {
    code: "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
    actionType: "RESOLVE_FORCE_MAJEURE",
    role: "ARBITRATOR",
    statementVersion: "1.1",
    text: "Tôi đã xem xét bằng chứng của yêu cầu bất khả kháng này đối chiếu với điều khoản hợp đồng đã ký, và quyết định trên là đánh giá độc lập của tôi. Tôi hiểu các bên được phản đối quyết định này trong 2 ngày làm việc, khi đó một Trọng tài khác của nền tảng sẽ xem xét lại.",
    templateHash:
      "83426a649798303464f86a638205c2759fb5c7b4d231c9ac03ba01a8aca43adc",
  },
  {
    code: "SETTLE_DISPUTE_AS_BUYER",
    actionType: "SETTLE_DISPUTE",
    role: "BUYER",
    statementVersion: "1.1",
    text: "Tôi đồng ý bên bán nhận [X] đồng cho đợt giao này, phần còn lại hoàn bên mua. Thoả thuận chỉ có hiệu lực khi bên kia xác nhận đúng con số này; khi đó tranh chấp kết thúc không bên nào có lỗi. Nếu không thoả thuận được, giám định tiếp tục. Khi thoả thuận có hiệu lực, nếu giám định đã được giao quá 4 giờ thì bên đã yêu cầu giám định (bên bán, nếu hệ thống tự yêu cầu) được ghi nhận là bên chịu phí giám định; nếu giám định đã làm mà chưa kết luận được thì phí được ghi nhận chia đôi; AgriContract không thu khoản phí này.",
    templateHash:
      "3f603de723e825fdee56c1577b9089f88f471fcb308e2371de237891566bda74",
  },
  {
    code: "SETTLE_DISPUTE_AS_SELLER",
    actionType: "SETTLE_DISPUTE",
    role: "SELLER",
    statementVersion: "1.1",
    text: "Tôi đồng ý bên bán nhận [X] đồng cho đợt giao này, phần còn lại hoàn bên mua. Thoả thuận chỉ có hiệu lực khi bên kia xác nhận đúng con số này; khi đó tranh chấp kết thúc không bên nào có lỗi. Nếu không thoả thuận được, giám định tiếp tục. Khi thoả thuận có hiệu lực, nếu giám định đã được giao quá 4 giờ thì bên đã yêu cầu giám định (bên bán, nếu hệ thống tự yêu cầu) được ghi nhận là bên chịu phí giám định; nếu giám định đã làm mà chưa kết luận được thì phí được ghi nhận chia đôi; AgriContract không thu khoản phí này.",
    templateHash:
      "3f603de723e825fdee56c1577b9089f88f471fcb308e2371de237891566bda74",
  },
  {
    code: "SIGN_CONTRACT_AS_BUYER",
    actionType: "SIGN_CONTRACT",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi xác nhận đã đọc toàn bộ hợp đồng có mã vân tay hiển thị bên dưới, hiểu rằng việc ký có hiệu lực ràng buộc tôi với tư cách bên mua, và đồng ý ký bằng mã OTP gửi tới email của tôi.",
    templateHash:
      "15edf21e5925d6b8b4feea9ec2e5c41a6c2545adae4a8d92042181ba70c2bd20",
  },
  {
    code: "SIGN_CONTRACT_AS_SELLER",
    actionType: "SIGN_CONTRACT",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi xác nhận đã đọc toàn bộ hợp đồng có mã vân tay hiển thị bên dưới, hiểu rằng việc ký có hiệu lực ràng buộc tôi với tư cách bên bán, và đồng ý ký bằng mã OTP gửi tới email của tôi.",
    templateHash:
      "edc44d9485eaeb56722edf8a85624d1c7a40f29e64f4b448d27712c930bfd403",
  },
  {
    code: "PROPOSE_MUTUAL_TERMINATION_AS_BUYER",
    actionType: "PROPOSE_MUTUAL_TERMINATION",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi đề nghị chấm dứt hợp đồng có mã vân tay hiển thị bên dưới theo thoả thuận. Tôi hiểu đề nghị chỉ có hiệu lực khi bên kia xác nhận trong 3 ngày làm việc; khi đó các đợt chưa tất toán dừng lại, tiền cọc hoàn về đúng chủ, tiền các đợt đã khoá chưa cân hoàn bên mua, không bên nào bị phạt hay khoá uy tín.",
    templateHash:
      "5704fe2057b211eed24c6562735874f9c5405a15907724feef1d23f3f339a101",
  },
  {
    code: "PROPOSE_MUTUAL_TERMINATION_AS_SELLER",
    actionType: "PROPOSE_MUTUAL_TERMINATION",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi đề nghị chấm dứt hợp đồng có mã vân tay hiển thị bên dưới theo thoả thuận. Tôi hiểu đề nghị chỉ có hiệu lực khi bên kia xác nhận trong 3 ngày làm việc; khi đó các đợt chưa tất toán dừng lại, tiền cọc hoàn về đúng chủ, tiền các đợt đã khoá chưa cân hoàn bên mua, không bên nào bị phạt hay khoá uy tín.",
    templateHash:
      "5704fe2057b211eed24c6562735874f9c5405a15907724feef1d23f3f339a101",
  },
  {
    code: "CONFIRM_MUTUAL_TERMINATION_AS_BUYER",
    actionType: "CONFIRM_MUTUAL_TERMINATION",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi đồng ý chấm dứt hợp đồng có mã vân tay hiển thị bên dưới theo đề nghị của bên kia: các đợt chưa tất toán dừng lại, tiền cọc hoàn về đúng chủ, tiền các đợt đã khoá chưa cân hoàn bên mua, không bên nào bị phạt hay khoá uy tín. Tôi hiểu việc này không làm lại được và đồng ý xác nhận bằng mã OTP gửi tới email của tôi.",
    templateHash:
      "839a2a6eadbca2f3ed654394c032e8e40799dad578527c622a334e15a04e72fb",
  },
  {
    code: "CONFIRM_MUTUAL_TERMINATION_AS_SELLER",
    actionType: "CONFIRM_MUTUAL_TERMINATION",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi đồng ý chấm dứt hợp đồng có mã vân tay hiển thị bên dưới theo đề nghị của bên kia: các đợt chưa tất toán dừng lại, tiền cọc hoàn về đúng chủ, tiền các đợt đã khoá chưa cân hoàn bên mua, không bên nào bị phạt hay khoá uy tín. Tôi hiểu việc này không làm lại được và đồng ý xác nhận bằng mã OTP gửi tới email của tôi.",
    templateHash:
      "839a2a6eadbca2f3ed654394c032e8e40799dad578527c622a334e15a04e72fb",
  },
  {
    code: "TERMINATE_FOR_BREACH_AS_BUYER",
    actionType: "TERMINATE_FOR_BREACH",
    role: "BUYER",
    statementVersion: "1.0",
    text: "Tôi yêu cầu chấm dứt hợp đồng có mã vân tay hiển thị bên dưới do bên kia vi phạm theo quyết định đã có hiệu lực. Tôi hiểu bên vi phạm mất toàn bộ tiền cọc và chịu phạt theo hợp đồng, tiền cọc của tôi được hoàn, tiền các đợt đã khoá chưa cân hoàn bên mua, việc này không làm lại được, và đồng ý xác nhận bằng mã OTP gửi tới email của tôi.",
    templateHash:
      "1a085af86747acd3105792fa1b28ba5db5ac799108d13b492993ea3a8eee977c",
  },
  {
    code: "TERMINATE_FOR_BREACH_AS_SELLER",
    actionType: "TERMINATE_FOR_BREACH",
    role: "SELLER",
    statementVersion: "1.0",
    text: "Tôi yêu cầu chấm dứt hợp đồng có mã vân tay hiển thị bên dưới do bên kia vi phạm theo quyết định đã có hiệu lực. Tôi hiểu bên vi phạm mất toàn bộ tiền cọc và chịu phạt theo hợp đồng, tiền cọc của tôi được hoàn, tiền các đợt đã khoá chưa cân hoàn bên mua, việc này không làm lại được, và đồng ý xác nhận bằng mã OTP gửi tới email của tôi.",
    templateHash:
      "1a085af86747acd3105792fa1b28ba5db5ac799108d13b492993ea3a8eee977c",
  },
]
