<#import "layout.ftlh" as layout>
<@layout.email title="Last Day to Submit" button="Go to survey">
    <@layout.headline>
        Today is the <b>last day</b> to submit your response to <b>${surveyName}</b>.
    </@layout.headline>
    <@layout.detail>
        <p style="margin: 0;">Submission deadline: <b>${deadline}</b></p>
    </@layout.detail>
</@layout.email>
