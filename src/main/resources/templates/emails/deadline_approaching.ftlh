<#import "layout.ftlh" as layout>
<@layout.email title="Deadline Approaching" button="Go to survey">
    <@layout.headline>
        Only <b>${daysLeft} days left</b> to submit your response to <b>${surveyName}</b>.
    </@layout.headline>
    <@layout.detail>
        <p style="margin: 0;">Submission deadline: <b>${deadline}</b></p>
    </@layout.detail>
</@layout.email>
